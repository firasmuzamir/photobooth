package com.photobooth.exception;

/** Another guest currently holds the booth. Maps to HTTP 409. */
public class BoothBusyException extends RuntimeException {
    public BoothBusyException(String message) {
        super(message);
    }
}
