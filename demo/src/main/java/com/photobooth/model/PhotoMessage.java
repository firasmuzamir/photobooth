package com.photobooth.model;

/**
 * What the Kiosk receives on /topic/photos when a photo is ready.
 *
 * The QR travels as a data URI rather than a URL so the Kiosk can render it
 * immediately with no second request and no extra endpoint to serve QR images.
 *
 * @param photoId   storage id of the finished photo
 * @param imageUrl  LAN URL the Kiosk puts in an &lt;img&gt; tag
 * @param qrDataUri "data:image/png;base64,..." QR encoding the DOWNLOAD url
 */
public record PhotoMessage(
        String photoId,
        String imageUrl,
        String qrDataUri
) {}
