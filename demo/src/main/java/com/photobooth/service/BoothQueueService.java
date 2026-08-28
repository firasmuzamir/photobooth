package com.photobooth.service;

import com.photobooth.model.QueuePosition;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * An ordered queue for the booth. The guest at the FRONT of the queue is the
 * one holding the booth — there is no separate "session" concept, because the
 * front of the queue and the booth holder are the same thing by definition.
 *
 * This replaced a plain lock. A lock can answer "is the booth busy?" but not
 * "how many people are ahead of me?", and it left everyone who was waiting
 * racing to grab the booth the instant it freed up — last to poll, first to
 * win, which is the opposite of a queue.
 *
 * Everything is synchronized rather than lock-free. The contention here is a
 * handful of phones at a party, so obvious correctness beats clever.
 */
@Service
public class BoothQueueService {

    private static final Logger log = LoggerFactory.getLogger(BoothQueueService.class);

    /**
     * A phone that stops polling for this long has closed the tab, walked off,
     * or gone to sleep. It loses its place so the queue keeps moving.
     * Generous enough to survive a hotspot hiccup (15 missed 2s polls).
     */
    private static final Duration STALE_AFTER = Duration.ofSeconds(30);

    /**
     * Maximum time any one guest may sit at the front of the queue. Stops a
     * guest who claims the booth and then just stares at their phone — or one
     * whose capture silently failed — from stalling everyone behind them.
     */
    private static final Duration MAX_HOLD = Duration.ofMinutes(2);

    /** Mutable so a heartbeat doesn't have to rebuild the map entry. */
    private static final class Entry {
        Instant lastSeen = Instant.now();
        /** When this ticket reached the front; null until it does. */
        Instant headSince;
    }

    /**
     * Insertion-ordered, so the first key is the current holder. Re-putting an
     * existing key does NOT change its position (that would need accessOrder),
     * which is exactly what lets a heartbeat refresh a guest without pushing
     * them to the back of the line.
     */
    private final LinkedHashMap<String, Entry> queue = new LinkedHashMap<>();

    /** Take a place in line. Returns position 0 if the booth was free. */
    public synchronized QueuePosition join() {
        prune();
        String ticket = UUID.randomUUID().toString();
        queue.put(ticket, new Entry());
        QueuePosition position = positionOf(ticket);
        log.info("Guest joined queue ticket={} ahead={}", ticket, position.ahead());
        return position;
    }

    /**
     * Heartbeat + position check, called on every poll from the phone.
     *
     * @return empty if the ticket is unknown or has aged out, so the caller
     *         can tell the guest to rejoin rather than silently hanging
     */
    public synchronized Optional<QueuePosition> refresh(String ticket) {
        prune();
        Entry entry = queue.get(ticket);
        if (entry == null) {
            return Optional.empty();
        }
        entry.lastSeen = Instant.now();
        return Optional.of(positionOf(ticket));
    }

    /** True only for the guest at the front — the one allowed to fire the shutter. */
    public synchronized boolean isHolder(String ticket) {
        prune();
        Iterator<String> it = queue.keySet().iterator();
        return it.hasNext() && it.next().equals(ticket);
    }

    /** Give up your place, whether you used the booth or not. */
    public synchronized void leave(String ticket) {
        if (queue.remove(ticket) != null) {
            log.info("Guest left queue ticket={}, {} still waiting", ticket, waitingCount());
        }
    }

    /** Someone is in the booth. */
    public synchronized boolean isBusy() {
        prune();
        return !queue.isEmpty();
    }

    /** How many guests are queued BEHIND the current holder. */
    public synchronized int waitingCount() {
        prune();
        return Math.max(0, queue.size() - 1);
    }

    private QueuePosition positionOf(String ticket) {
        int ahead = 0;
        for (String key : queue.keySet()) {
            if (key.equals(ticket)) {
                break;
            }
            ahead++;
        }
        return new QueuePosition(ticket, ahead, ahead == 0);
    }

    /** Drop abandoned tickets, then enforce the cap on time spent at the front. */
    private void prune() {
        Instant now = Instant.now();

        queue.entrySet().removeIf(e -> {
            boolean stale = e.getValue().lastSeen.isBefore(now.minus(STALE_AFTER));
            if (stale) {
                log.info("Dropped abandoned ticket {}", e.getKey());
            }
            return stale;
        });

        // Loop, because evicting one holder promotes the next — who may also
        // have been at the front too long if the app sat idle for a while.
        while (!queue.isEmpty()) {
            Map.Entry<String, Entry> head = queue.entrySet().iterator().next();
            Entry entry = head.getValue();
            if (entry.headSince == null) {
                entry.headSince = now; // just reached the front — start their clock
                break;
            }
            if (entry.headSince.isBefore(now.minus(MAX_HOLD))) {
                log.info("Booth holder {} exceeded max hold of {}", head.getKey(), MAX_HOLD);
                queue.remove(head.getKey());
            } else {
                break;
            }
        }
    }
}
