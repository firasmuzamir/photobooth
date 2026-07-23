package com.photobooth.controller;

import com.photobooth.repository.PhotoStorageRepository;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves finished photos over HTTP.
 *
 *   GET /photo/{id}           -> shows the image inline (Kiosk <img> uses this)
 *   GET /photo/{id}/download  -> forces a file download (guest's phone uses this)
 *
 * Note: this reads straight from the repository. There's no PhotoService in
 * between because these are pure pass-through reads with zero business logic —
 * a service here would just forward the call. The moment we add real logic
 * (access rules, view counting, transforming), we'd introduce one.
 */
@RestController
@RequestMapping("/photo")
public class PhotoController {

    private final PhotoStorageRepository photoStorage;

    public PhotoController(PhotoStorageRepository photoStorage) {
        this.photoStorage = photoStorage;
    }

    /** Display the photo inline — used by the Kiosk screen. */
    @GetMapping("/{id}")
    public ResponseEntity<Resource> view(@PathVariable String id) {
        return photoStorage.findById(id)
                .map(resource -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .body(resource))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Force a download with a friendly filename — used by the guest's phone. */
    @GetMapping("/{id}/download")
    public ResponseEntity<Resource> download(@PathVariable String id) {
        return photoStorage.findById(id)
                .map(resource -> ResponseEntity.ok()
                        .contentType(MediaType.IMAGE_JPEG)
                        .header(HttpHeaders.CONTENT_DISPOSITION,
                                "attachment; filename=\"magazine-photo.jpg\"")
                        .body(resource))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}