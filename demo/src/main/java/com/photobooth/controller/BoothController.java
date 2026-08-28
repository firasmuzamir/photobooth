package com.photobooth.controller;

import com.photobooth.exception.BoothBusyException;
import com.photobooth.exception.TicketExpiredException;
import com.photobooth.model.BoothStatus;
import com.photobooth.model.JoinInfo;
import com.photobooth.model.QueuePosition;
import com.photobooth.service.BoothQueueService;
import com.photobooth.service.CameraService;
import com.photobooth.service.LanUrlService;
import com.photobooth.service.QrCodeService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Drives the booth from the guest's phone.
 *
 *   GET  /booth/join            -> QR + URL for the kiosk's idle screen
 *   GET  /booth/status          -> { busy, waiting } for the kiosk
 *   POST /booth/queue           -> take a place in line, get a ticket
 *   GET  /booth/queue/{ticket}  -> heartbeat + "how many ahead of me?"
 *   POST /booth/capture         -> fire the shutter (front of the queue only)
 *   POST /booth/leave           -> give up your place
 *
 * The finished photo is NOT returned here — it arrives over WebSocket on
 * /topic/photos once the watcher has composited it, which both the Kiosk and
 * the guest's phone are subscribed to.
 */
@RestController
@RequestMapping("/booth")
public class BoothController {

    private static final Logger log = LoggerFactory.getLogger(BoothController.class);

    /** Proves which place in line the caller holds. */
    private static final String TICKET_HEADER = "X-Booth-Ticket";

    private final BoothQueueService queue;
    private final CameraService cameraService;
    private final LanUrlService lanUrls;
    private final QrCodeService qrCodeService;

    public BoothController(BoothQueueService queue,
                           CameraService cameraService,
                           LanUrlService lanUrls,
                           QrCodeService qrCodeService) {
        this.queue = queue;
        this.cameraService = cameraService;
        this.lanUrls = lanUrls;
        this.qrCodeService = qrCodeService;
    }

    /**
     * The QR the Kiosk shows on its idle screen. Generated server-side because
     * only the server knows the LAN address a phone must dial — the Kiosk
     * browser would encode its own origin, which may well be localhost.
     */
    @GetMapping("/join")
    public JoinInfo join() {
        String url = lanUrls.guestApp();
        return new JoinInfo(url, qrCodeService.generatePngDataUri(url));
    }

    /** Booth-wide state, for screens that don't hold a ticket. */
    @GetMapping("/status")
    public BoothStatus status() {
        return new BoothStatus(queue.isBusy(), queue.waitingCount());
    }

    /** Step 1: a guest scans the QR and takes a place in line. */
    @PostMapping("/queue")
    public QueuePosition takeTicket() {
        return queue.join();
    }

    /**
     * Step 2: the phone polls this every couple of seconds. It doubles as the
     * heartbeat that proves the guest is still there — stop calling it and the
     * queue moves on without you.
     */
    @GetMapping("/queue/{ticket}")
    public QueuePosition position(@PathVariable String ticket) {
        return queue.refresh(ticket)
                .orElseThrow(() -> new TicketExpiredException("Your place in the queue expired"));
    }

    /**
     * Step 3: the phone has finished its countdown — fire the Nikon.
     *
     * Returns 202: the shutter has fired, but the composited photo does not
     * exist yet. It shows up on /topic/photos a moment later.
     */
    @PostMapping("/capture")
    public ResponseEntity<Void> capture(@RequestHeader(TICKET_HEADER) String ticket) {
        if (!queue.isHolder(ticket)) {
            log.warn("Rejected capture from ticket {} — not at the front of the queue", ticket);
            throw new BoothBusyException("It's not your turn yet");
        }
        cameraService.triggerCapture();
        return ResponseEntity.accepted().build();
    }

    /** Step 4: done (or gave up) — let the next guest through. */
    @PostMapping("/leave")
    public ResponseEntity<Void> leave(@RequestHeader(TICKET_HEADER) String ticket) {
        queue.leave(ticket);
        return ResponseEntity.noContent().build();
    }
}
