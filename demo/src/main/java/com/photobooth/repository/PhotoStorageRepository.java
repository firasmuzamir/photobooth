package com.photobooth.repository;

import org.springframework.core.io.Resource;

import java.awt.image.BufferedImage;
import java.util.Optional;

/**
 * Abstraction over WHERE and HOW processed photos are stored.
 *
 * Right now the only implementation writes JPG files to a local folder, but
 * because callers depend on this interface (not the implementation), you could
 * later add a database- or cloud-backed version without touching any service
 * or controller. That is the entire point of the repository layer.
 */
public interface PhotoStorageRepository {

    /**
     * Persist a finished (already-composited) photo.
     *
     * @param image the final image to store
     * @return a newly generated photo id used to retrieve it later
     */
    String save(BufferedImage image);

    /**
     * Load a stored photo as a streamable Resource, if it exists.
     * Returning a Resource (not raw bytes) means the controller can hand it
     * straight to Spring to stream, and never has to do file I/O itself.
     */
    Optional<Resource> findById(String id);

    /** Quick existence check without loading the file. */
    boolean exists(String id);
}