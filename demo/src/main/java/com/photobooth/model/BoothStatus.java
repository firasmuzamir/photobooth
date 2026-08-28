package com.photobooth.model;

/**
 * Overall booth state, for anyone who isn't holding a ticket (the kiosk).
 *
 * @param busy    someone is in the booth
 * @param waiting how many guests are queued behind them
 */
public record BoothStatus(boolean busy, int waiting) {}
