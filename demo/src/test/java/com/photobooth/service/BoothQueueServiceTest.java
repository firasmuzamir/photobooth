package com.photobooth.service;

import com.photobooth.model.QueuePosition;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Plain unit tests — the queue is pure logic and needs no Spring context. */
class BoothQueueServiceTest {

    private final BoothQueueService queue = new BoothQueueService();

    @Test
    void firstGuestGetsTheBoothImmediately() {
        QueuePosition first = queue.join();

        assertEquals(0, first.ahead());
        assertTrue(first.yourTurn());
        assertTrue(queue.isHolder(first.ticket()));
        assertTrue(queue.isBusy());
    }

    @Test
    void laterGuestsAreToldHowManyAreAhead() {
        queue.join();
        QueuePosition second = queue.join();
        QueuePosition third = queue.join();

        assertEquals(1, second.ahead());
        assertFalse(second.yourTurn());
        assertEquals(2, third.ahead());
        assertEquals(2, queue.waitingCount());
    }

    @Test
    void leavingPromotesExactlyTheNextGuestInLine() {
        QueuePosition a = queue.join();
        QueuePosition b = queue.join();
        QueuePosition c = queue.join();

        queue.leave(a.ticket());

        assertTrue(queue.isHolder(b.ticket()), "the next in line takes the booth");
        assertFalse(queue.isHolder(c.ticket()));
        assertEquals(0, queue.refresh(b.ticket()).orElseThrow().ahead());
        assertEquals(1, queue.refresh(c.ticket()).orElseThrow().ahead(), "c moves up, not to the front");
    }

    @Test
    void onlyTheFrontOfTheQueueMayFireTheShutter() {
        QueuePosition a = queue.join();
        QueuePosition b = queue.join();

        assertTrue(queue.isHolder(a.ticket()));
        assertFalse(queue.isHolder(b.ticket()), "a queued guest must not be able to trigger the camera");
    }

    /** A heartbeat must not cost you your place — that would shuffle the line. */
    @Test
    void refreshingKeepsYourPosition() {
        queue.join();
        QueuePosition b = queue.join();
        queue.join();

        for (int i = 0; i < 5; i++) {
            assertEquals(1, queue.refresh(b.ticket()).orElseThrow().ahead());
        }
    }

    @Test
    void unknownTicketIsReportedSoThePhoneCanRejoin() {
        queue.join();
        assertTrue(queue.refresh("never-issued").isEmpty());
    }

    @Test
    void leavingWithAnUnknownTicketDoesNotDisturbTheQueue() {
        QueuePosition holder = queue.join();

        queue.leave("someone-elses-ticket");

        assertTrue(queue.isHolder(holder.ticket()), "a stranger must not be able to evict the holder");
    }

    /**
     * Several phones tapping at once must produce a real ordering, not a tie —
     * every guest needs a distinct place or the "N ahead of you" count lies.
     */
    @Test
    void concurrentJoinsProduceDistinctPositions() throws Exception {
        int guests = 32;
        try (ExecutorService pool = Executors.newFixedThreadPool(guests)) {
            List<Callable<QueuePosition>> tasks = IntStream.range(0, guests)
                    .<Callable<QueuePosition>>mapToObj(i -> queue::join)
                    .toList();

            Set<Integer> positions = new java.util.HashSet<>();
            Set<String> tickets = new java.util.HashSet<>();
            for (Future<QueuePosition> future : pool.invokeAll(tasks)) {
                QueuePosition position = future.get();
                positions.add(position.ahead());
                tickets.add(position.ticket());
            }

            assertEquals(guests, tickets.size(), "every guest gets a unique ticket");
            assertEquals(guests, positions.size(), "every guest gets a unique place in line");
            assertEquals(0, positions.stream().min(Integer::compareTo).orElseThrow());
            assertEquals(guests - 1, positions.stream().max(Integer::compareTo).orElseThrow());
        }
    }
}
