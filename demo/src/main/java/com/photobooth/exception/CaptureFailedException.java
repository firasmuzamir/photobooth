package com.photobooth.exception;

/** The shutter did not fire: camera off, unplugged, or digiCamControl errored. */
public class CaptureFailedException extends RuntimeException {
    public CaptureFailedException(String message) {
        super(message);
    }

    public CaptureFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
