package com.photobooth.service;

import com.photobooth.config.PhotoboothProperties;
import com.photobooth.exception.CaptureFailedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.TimeUnit;

/**
 * Fires the Nikon by shelling out to digiCamControl's CameraControlCmd.exe.
 *
 * Note what this class does NOT do: it never sees the resulting photo.
 * digiCamControl writes the JPG into the capture folder and
 * {@link FileWatcherService} picks it up from there. Keeping the trigger and
 * the pickup decoupled is what lets the whole pipeline be tested by dropping a
 * file into a folder.
 */
@Service
public class CameraService {

    private static final Logger log = LoggerFactory.getLogger(CameraService.class);

    /** A DSLR that hasn't responded in this long is off, asleep, or unplugged. */
    private static final long CAPTURE_TIMEOUT_SECONDS = 30;

    /** Bundled stand-in photo used when camera-simulation is on. */
    private static final String SAMPLE_CAPTURE = "sample-capture.jpg";

    private final Path cameraControlCmd;
    private final Path captureDir;
    private final boolean simulation;

    public CameraService(PhotoboothProperties props) {
        this.cameraControlCmd = Paths.get(props.cameraControlCmdPath());
        this.captureDir = Paths.get(props.captureDir()).toAbsolutePath().normalize();
        this.simulation = props.cameraSimulation();
        if (simulation) {
            log.warn("Camera SIMULATION mode is on — captures are faked from {}", SAMPLE_CAPTURE);
        }
    }

    /**
     * Fire the shutter and return once the camera has acknowledged. The photo
     * itself arrives asynchronously via the capture folder.
     *
     * @throws CaptureFailedException if the shutter did not fire
     */
    public void triggerCapture() {
        if (simulation) {
            simulateCapture();
            return;
        }

        // Checked here rather than at startup on purpose: a missing exe should
        // fail the capture the guest just requested, not prevent the whole app
        // from booting (which would also break every non-Windows dev machine).
        if (!Files.isRegularFile(cameraControlCmd)) {
            throw new CaptureFailedException("CameraControlCmd.exe not found at " + cameraControlCmd);
        }

        ProcessBuilder builder = new ProcessBuilder(cameraControlCmd.toString(), "/capture");
        builder.redirectErrorStream(true); // fold stderr into stdout for one clean log

        Process process = null;
        try {
            log.info("Firing shutter via {}", cameraControlCmd.getFileName());
            process = builder.start();

            if (!process.waitFor(CAPTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new CaptureFailedException(
                        "Camera did not respond within " + CAPTURE_TIMEOUT_SECONDS + "s");
            }

            String output = readOutput(process);
            int exitCode = process.exitValue();
            if (exitCode != 0) {
                throw new CaptureFailedException(
                        "CameraControlCmd exited with code " + exitCode + ": " + output);
            }
            log.debug("CameraControlCmd output: {}", output);
        } catch (IOException e) {
            throw new CaptureFailedException("Could not run " + cameraControlCmd, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (process != null) {
                process.destroyForcibly();
            }
            throw new CaptureFailedException("Interrupted while waiting for the camera", e);
        }
    }

    /**
     * Copy the bundled sample into the capture folder. The WatchService cannot
     * tell the difference, so everything downstream runs exactly as it would
     * with a real camera.
     */
    private void simulateCapture() {
        Path target = captureDir.resolve("simulated-" + System.currentTimeMillis() + ".jpg");
        try (InputStream in = new ClassPathResource(SAMPLE_CAPTURE).getInputStream()) {
            Files.createDirectories(captureDir);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            log.info("Simulated capture written to {}", target.getFileName());
        } catch (IOException e) {
            throw new CaptureFailedException("Could not write simulated capture", e);
        }
    }

    private String readOutput(Process process) throws IOException {
        try (InputStream in = process.getInputStream()) {
            return new String(in.readAllBytes()).trim();
        }
    }
}
