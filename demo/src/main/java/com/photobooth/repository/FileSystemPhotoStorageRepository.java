package com.photobooth.repository;

import com.photobooth.config.PhotoboothProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Repository;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.UUID;

// This is where the spring boot web app talks to the database in this case
// its the filesystem locally

@Repository
public class FileSystemPhotoStorageRepository implements PhotoStorageRepository {

    private static final Logger log = LoggerFactory.getLogger(FileSystemPhotoStorageRepository.class);
    private static final String EXT = "jpg"; // change this according to picture type

    private final Path processedDir;

    public FileSystemPhotoStorageRepository(PhotoboothProperties props) {
        this.processedDir = Paths.get(props.processedDir()).normalize();
    }

    @Override
    public String save(BufferedImage image) {
        String id = UUID.randomUUID().toString();
        Path target = processedDir.resolve(id + "." + EXT);
        try {
            Files.createDirectories(processedDir);
            boolean written = ImageIO.write(image, EXT, target.toFile());
            if (!written) {
                // ImageIO returns false if no writer for the format was found.
                throw new IllegalStateException("No JPG writer available on this JVM");
            }
            log.info("Saved processed photo id={}", id);
            return id;
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to save processed photo " + id, e);
        }
    }

    @Override
    public Optional<Resource> findById(String id) {
        return resolveSafely(id)
                .filter(Files::exists)
                .map(FileSystemResource::new);
    }

    @Override
    public boolean exists(String id) {
        return resolveSafely(id).filter(Files::exists).isPresent();
    }

    /**
     * Build the file path for an id, but refuse anything that would escape the
     * processed folder (e.g. an id like "../../secret"). The id will eventually
     * arrive from an HTTP request, so we never trust it blindly. On an offline
     * booth the risk is low, but this is the correct habit to build.
     */
    private Optional<Path> resolveSafely(String id) {
        if (id == null || id.isBlank()) {
            return Optional.empty();
        }
        Path candidate = processedDir.resolve(id + "." + EXT).normalize();
        if (!candidate.startsWith(processedDir)) {
            log.warn("Rejected suspicious photo id: {}", id);
            return Optional.empty();
        }
        return Optional.of(candidate);
    }
}