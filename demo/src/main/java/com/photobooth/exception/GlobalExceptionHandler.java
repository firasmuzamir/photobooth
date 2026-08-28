package com.photobooth.exception;

import com.photobooth.model.ApiError;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * Turns exceptions into the small JSON error body the React app expects, so no
 * controller has to build error responses by hand.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** 409 is the signal the Guest app uses to switch to the "Please Wait" screen. */
    @ExceptionHandler(BoothBusyException.class)
    public ResponseEntity<ApiError> handleBoothBusy(BoothBusyException e) {
        return build(HttpStatus.CONFLICT, e.getMessage());
    }

    /** 404 tells the phone to quietly rejoin the queue rather than hang. */
    @ExceptionHandler(TicketExpiredException.class)
    public ResponseEntity<ApiError> handleTicketExpired(TicketExpiredException e) {
        return build(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(CaptureFailedException.class)
    public ResponseEntity<ApiError> handleCaptureFailed(CaptureFailedException e) {
        // Worth a full stack trace: this usually means real hardware trouble
        // (camera off, USB unplugged) that someone needs to go fix.
        log.error("Capture failed", e);
        return build(HttpStatus.INTERNAL_SERVER_ERROR,
                "The camera did not respond. Please ask a host for help.");
    }

    /** A phone that never claimed a session will omit the header entirely. */
    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<ApiError> handleMissingHeader(MissingRequestHeaderException e) {
        return build(HttpStatus.BAD_REQUEST, "Missing " + e.getHeaderName() + " — please scan the QR again");
    }

    /**
     * A request for a static file that isn't there (most often {@code /} or
     * {@code /index.html} before the React bundle has been built into
     * {@code static/}). It's a missing resource, not a server fault, so it must
     * not fall through to the 500 handler below.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ApiError> handleNoResource(NoResourceFoundException e) {
        log.warn("No static resource for {} — has the frontend been built into static/?", e.getResourcePath());
        return build(HttpStatus.NOT_FOUND, "Not found");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception e) {
        log.error("Unexpected error", e);
        // Deliberately vague: guests should never see a Java stack trace.
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong. Please try again.");
    }

    private ResponseEntity<ApiError> build(HttpStatus status, String message) {
        return ResponseEntity.status(status).body(new ApiError(status.value(), message));
    }
}
