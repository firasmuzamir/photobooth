package com.photobooth.service;

import com.photobooth.config.PhotoboothProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.ClosedWatchServiceException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchEvent;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.Locale;
import java.util.Set;

/**
 * Watches the capture folder for JPGs dropped by digiCamControl and hands each
 * new one to {@link ImageProcessingService}.
 *
 * This is the bridge between "the camera fired" and "a magazine cover exists".
 * Nothing else triggers the pipeline.
 *
 * The subtle part is {@link #waitUntilStable}: ENTRY_CREATE fires the moment the
 * file is *created*, which on a ~25MB DSLR JPG is well before the bytes have
 * finished landing. Reading it immediately gives you a truncated image or a
 * null from ImageIO. So we poll size + last-modified until they stop changing
 * and only then process.
 */
@Service
public class FileWatcherService {

    private static final Logger log = LoggerFactory.getLogger(FileWatcherService.class);

    private static final Set<String> IMAGE_EXTENSIONS = Set.of(".jpg", ".jpeg");

    /** How often to re-check a growing file. */
    private static final long POLL_INTERVAL_MS = 250;
    /** Consecutive identical polls required before we call a file "done". */
    private static final int STABLE_POLLS_REQUIRED = 3;
    /** Give up on a file that never settles, so one bad write can't hang the thread. */
    private static final long STABILITY_TIMEOUT_MS = 30_000;

    private final ImageProcessingService imageProcessingService;
    private final Path captureDir;

    private WatchService watchService;
    private Thread watchThread;
    private volatile boolean running;

    public FileWatcherService(ImageProcessingService imageProcessingService,
                              PhotoboothProperties props) {
        this.imageProcessingService = imageProcessingService;
        this.captureDir = Paths.get(props.captureDir()).toAbsolutePath().normalize();
    }

    @PostConstruct
    void start() {
        try {
            // Create rather than fail: on a fresh machine this folder legitimately
            // does not exist yet, and digiCamControl would create it on first
            // capture anyway. We need it to exist NOW so we can register a watch.
            Files.createDirectories(captureDir);

            watchService = FileSystems.getDefault().newWatchService();
            captureDir.register(watchService, StandardWatchEventKinds.ENTRY_CREATE);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot watch capture dir " + captureDir, e);
        }

        running = true;
        // Daemon: this thread must never keep the JVM alive on shutdown.
        watchThread = new Thread(this::watchLoop, "photo-capture-watcher");
        watchThread.setDaemon(true);
        watchThread.start();

        log.info("File watcher started on {}", captureDir);
    }

    @PreDestroy
    void stop() {
        running = false;
        try {
            if (watchService != null) {
                watchService.close(); // unblocks the take() below
            }
        } catch (IOException e) {
            log.warn("Error closing watch service", e);
        }
        log.info("File watcher stopped");
    }

    private void watchLoop() {
        while (running) {
            WatchKey key;
            try {
                key = watchService.take(); // blocks until something appears
            } catch (ClosedWatchServiceException e) {
                return; // normal shutdown path
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }

            for (WatchEvent<?> event : key.pollEvents()) {
                if (event.kind() == StandardWatchEventKinds.OVERFLOW) {
                    // Events were dropped because they arrived faster than we drained
                    // them. One booth guest at a time makes this near-impossible, but
                    // silently ignoring it would be a lie.
                    log.warn("Watch event overflow — a capture may have been missed");
                    continue;
                }
                Path fileName = (Path) event.context();
                handleNewFile(captureDir.resolve(fileName));
            }

            // Reset to keep receiving events. If the directory became inaccessible
            // (unplugged drive, deleted folder) reset() returns false and the key
            // is dead — there is nothing left to watch.
            if (!key.reset()) {
                log.error("Capture directory {} is no longer accessible; watcher stopping", captureDir);
                return;
            }
        }
    }

    private void handleNewFile(Path file) {
        if (!isImage(file)) {
            log.debug("Ignoring non-image file {}", file.getFileName());
            return;
        }
        try {
            if (!waitUntilStable(file)) {
                log.warn("Gave up waiting for {} to finish writing", file.getFileName());
                return;
            }
            log.debug("New capture ready: {}", file.getFileName());
            String id = imageProcessingService.process(file);
            log.info("Capture {} processed as photo id={}", file.getFileName(), id);
        } catch (Exception e) {
            // Never let one bad file kill the watcher thread — the booth has to
            // survive a corrupt capture and keep working for the next guest.
            log.error("Failed to process capture {}", file.getFileName(), e);
        }
    }

    private boolean isImage(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return IMAGE_EXTENSIONS.stream().anyMatch(name::endsWith);
    }

    /**
     * Block until the file stops growing, i.e. size and last-modified are
     * unchanged across several consecutive polls.
     *
     * @return true if the file settled, false if it vanished or timed out
     */
    private boolean waitUntilStable(Path file) throws InterruptedException {
        long deadline = System.currentTimeMillis() + STABILITY_TIMEOUT_MS;
        long lastSize = -1;
        long lastModified = -1;
        int stablePolls = 0;

        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(POLL_INTERVAL_MS);

            long size;
            long modified;
            try {
                size = Files.size(file);
                modified = Files.getLastModifiedTime(file).toMillis();
            } catch (IOException e) {
                // File may be briefly locked by the writer, or already gone.
                if (!Files.exists(file)) {
                    return false;
                }
                stablePolls = 0;
                continue;
            }

            if (size == lastSize && modified == lastModified) {
                if (++stablePolls >= STABLE_POLLS_REQUIRED) {
                    return size > 0; // a 0-byte file is not a photo
                }
            } else {
                stablePolls = 0;
                lastSize = size;
                lastModified = modified;
            }
        }
        return false;
    }
}
