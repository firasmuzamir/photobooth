package com.photobooth.service;

import com.photobooth.model.PhotoMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

/**
 * Announces a finished photo to the Kiosk over WebSocket.
 *
 * This is the one place that knows how to turn a photo id into URLs a *phone*
 * can open. That distinction is the whole reason this class exists: the server
 * is happy with localhost, but the QR is scanned by a different device, so
 * every URL here must use the LAN address from photobooth.public-host.
 * A localhost URL in the QR is the classic way to break this app.
 */
@Service
public class PhotoNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PhotoNotificationService.class);

    /** The Kiosk subscribes here. */
    private static final String PHOTOS_TOPIC = "/topic/photos";

    private final SimpMessagingTemplate messagingTemplate;
    private final QrCodeService qrCodeService;
    private final LanUrlService lanUrls;

    public PhotoNotificationService(SimpMessagingTemplate messagingTemplate,
                                    QrCodeService qrCodeService,
                                    LanUrlService lanUrls) {
        this.messagingTemplate = messagingTemplate;
        this.qrCodeService = qrCodeService;
        this.lanUrls = lanUrls;
    }

    /**
     * Build the LAN URLs + QR for a finished photo and push them to the Kiosk.
     *
     * @return the message that was broadcast (handy for tests and for the REST
     *         layer, which returns the same payload to the guest's phone)
     */
    public PhotoMessage notifyPhotoReady(String photoId) {
        PhotoMessage message = buildMessage(photoId);
        messagingTemplate.convertAndSend(PHOTOS_TOPIC, message);
        log.info("Pushed photo {} to {}", photoId, PHOTOS_TOPIC);
        return message;
    }

    /** The same payload without broadcasting — used by REST responses. */
    public PhotoMessage buildMessage(String photoId) {
        return new PhotoMessage(
                photoId,
                lanUrls.photo(photoId),
                qrCodeService.generatePngDataUri(lanUrls.photoDownload(photoId)));
    }
}
