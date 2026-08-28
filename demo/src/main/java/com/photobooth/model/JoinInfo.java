package com.photobooth.model;

/**
 * The Kiosk's idle screen: a QR that sends a guest's phone to the Guest app.
 *
 * @param url        LAN URL of the Guest web app
 * @param qrDataUri  "data:image/png;base64,..." QR encoding that url
 */
public record JoinInfo(String url, String qrDataUri) {}
