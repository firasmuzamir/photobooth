package com.photobooth.model;

/**
 * A guest's place in line.
 *
 * @param ticket   opaque id the phone sends back to heartbeat, shoot, and leave
 * @param ahead    how many guests are in front — 0 means the booth is yours
 * @param yourTurn convenience for the UI; always {@code ahead == 0}
 */
public record QueuePosition(String ticket, int ahead, boolean yourTurn) {}
