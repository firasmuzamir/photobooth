package com.photobooth.service;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.client.j2se.BufferedImageLuminanceSource;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QrCodeServiceTest {

    private static final String URL = "http://192.168.137.1:8080/photo/test/download";

    private final QrCodeService qrCodeService = new QrCodeService();

    /**
     * Encode, then actually decode the PNG back. Asserting only on byte length
     * would pass even if we generated an unscannable smudge — the whole point
     * of this code is that a phone camera can read it.
     */
    @Test
    void generatesScannableQr() throws Exception {
        byte[] png = qrCodeService.generatePng(URL);
        assertTrue(png.length > 0, "expected PNG bytes");

        var image = ImageIO.read(new ByteArrayInputStream(png));
        var bitmap = new BinaryBitmap(new HybridBinarizer(new BufferedImageLuminanceSource(image)));
        assertEquals(URL, new QRCodeReader().decode(bitmap).getText());
    }

    @Test
    void wrapsPngAsDataUri() {
        String dataUri = qrCodeService.generatePngDataUri(URL);
        assertTrue(dataUri.startsWith("data:image/png;base64,"), dataUri.substring(0, 32));
    }
}
