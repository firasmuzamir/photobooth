package com.photobooth.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Base64;
import java.util.EnumMap;
import java.util.Map;

/**
 * Turns any string (for us, a photo download URL) into a QR code PNG.
 *
 * Deliberately "dumb": it encodes whatever text it is handed and knows nothing
 * about photos, ids, or the LAN. Deciding WHAT url to encode is a higher-level
 * concern — keeping this class single-purpose makes it trivially reusable.
 */
@Service
public class QrCodeService {

    private static final Logger log = LoggerFactory.getLogger(QrCodeService.class);
    private static final int DEFAULT_SIZE = 400; // px, square
    private static final int QUIET_ZONE = 2;     // white margin (in modules)

    // QRCodeWriter is stateless, so one shared instance is safe.
    private final QRCodeWriter writer = new QRCodeWriter();

    /** Raw PNG bytes of a QR encoding {@code content}. */
    public byte[] generatePng(String content) {
        Map<EncodeHintType, Object> hints = new EnumMap<>(EncodeHintType.class);
        hints.put(EncodeHintType.CHARACTER_SET, "UTF-8");
        hints.put(EncodeHintType.MARGIN, QUIET_ZONE);
        // Medium error correction copes well with glare/reflection when a phone
        // scans the code off a bright kiosk screen.
        hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M);

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BitMatrix matrix = writer.encode(
                    content, BarcodeFormat.QR_CODE, DEFAULT_SIZE, DEFAULT_SIZE, hints);
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException e) {
            throw new IllegalStateException("Could not encode QR for: " + content, e);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not write QR PNG", e);
        }
    }

    /**
     * The same QR as a data URI, ready to drop straight into a WebSocket message
     * or an &lt;img src="..."&gt; on the Kiosk — no extra endpoint or file needed.
     */
    public String generatePngDataUri(String content) {
        String base64 = Base64.getEncoder().encodeToString(generatePng(content));
        log.debug("Generated QR for {}", content);
        return "data:image/png;base64," + base64;
    }
}