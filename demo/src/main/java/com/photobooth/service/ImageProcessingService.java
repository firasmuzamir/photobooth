package com.photobooth.service;

import com.photobooth.config.PhotoboothProperties;
import com.photobooth.repository.PhotoStorageRepository;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Turns a raw DSLR capture into a finished "magazine cover" photo:
 *   1. read the capture
 *   2. draw it onto an opaque canvas, scaled to fill
 *   3. draw the transparent magazine PNG on top
 *   4. hand the flattened result to the storage repository
 *
 * The FileWatcherService calls process() whenever a new JPG lands.
 */
@Service
public class ImageProcessingService {

    private static final Logger log = LoggerFactory.getLogger(ImageProcessingService.class);

    private final PhotoStorageRepository photoStorage;
    private final PhotoNotificationService photoNotification;
    private final Path overlayPath;

    // Loaded once at startup and reused. Safe to share: we only ever READ from
    // it as a drawing source, never modify it, and the booth processes one
    // photo at a time anyway.
    private BufferedImage overlay;

    public ImageProcessingService(PhotoStorageRepository photoStorage,
                                  PhotoNotificationService photoNotification,
                                  PhotoboothProperties props) {
        this.photoStorage = photoStorage;
        this.photoNotification = photoNotification;
        this.overlayPath = Paths.get(props.overlayPath());
    }

    @PostConstruct
    void loadOverlay() {
        try {
            if (!Files.exists(overlayPath)) {
                // Fail fast at startup — you want to discover a missing overlay
                // now, not in the middle of a live event.
                throw new IllegalStateException("Overlay PNG not found at " + overlayPath);
            }
            this.overlay = ImageIO.read(overlayPath.toFile());
            if (overlay == null) {
                throw new IllegalStateException("Overlay is not a readable image: " + overlayPath);
            }
            log.info("Loaded magazine overlay {} ({}x{})",
                    overlayPath.getFileName(), overlay.getWidth(), overlay.getHeight());
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read overlay " + overlayPath, e);
        }
    }

    /**
     * @return the storage id of the finished photo (used to build the QR/download URL)
     */
    public String process(Path sourceCapture) {
        BufferedImage photo = readImage(sourceCapture);
        BufferedImage composite = compose(photo);
        String id = photoStorage.save(composite);
        log.info("Processed {} -> photo id={}", sourceCapture.getFileName(), id);

        // Direct call, chosen for simplicity: the pipeline is short and there is
        // exactly one consumer. Publishing a Spring ApplicationEvent here would
        // decouple processing from delivery and is the obvious future refactor
        // if a second consumer (printing, an archive log) ever appears.
        photoNotification.notifyPhotoReady(id);
        return id;
    }

    private BufferedImage compose(BufferedImage photo) {
        int outW = overlay.getWidth();
        int outH = overlay.getHeight();

        // TYPE_INT_RGB has NO alpha channel. Because the photo fills the whole
        // canvas underneath, the result is fully opaque and saves cleanly as
        // JPG — this is where the "JPEG can't store transparency" problem gets
        // solved for good.
        BufferedImage canvas = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = canvas.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);

            // "Cover" fit: scale the photo up just enough to fill the canvas,
            // then center it. Overflow is clipped by the canvas edges. Use
            // Math.max for "cover"; Math.min would be "fit-inside-with-borders".
            double scale = Math.max((double) outW / photo.getWidth(),
                                    (double) outH / photo.getHeight());
            int scaledW = (int) Math.round(photo.getWidth() * scale);
            int scaledH = (int) Math.round(photo.getHeight() * scale);
            int x = (outW - scaledW) / 2;
            int y = (outH - scaledH) / 2;

            g.drawImage(photo, x, y, scaledW, scaledH, null);  // photo behind
            g.drawImage(overlay, 0, 0, outW, outH, null);      // magazine on top
        } finally {
            g.dispose(); // always release the native graphics resources
        }
        return canvas;
    }

    private BufferedImage readImage(Path file) {
        try {
            BufferedImage img = ImageIO.read(file.toFile());
            if (img == null) {
                // ImageIO returns null (not an exception) for corrupt/unsupported files.
                throw new IllegalStateException("Unsupported or corrupt image: " + file);
            }
            return img;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read capture " + file, e);
        }
    }
}