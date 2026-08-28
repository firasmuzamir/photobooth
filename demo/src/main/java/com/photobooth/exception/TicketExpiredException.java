package com.photobooth.exception;

/**
 * The guest's queue ticket is no longer known — they stopped polling long
 * enough to be dropped, or the server restarted. Maps to HTTP 404 so the phone
 * can quietly rejoin the queue instead of hanging on a dead ticket.
 */
public class TicketExpiredException extends RuntimeException {
    public TicketExpiredException(String message) {
        super(message);
    }
}
