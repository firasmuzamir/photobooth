package com.photobooth.model;

/**
 * Uniform error body so the React app can show a message without special-casing
 * every endpoint.
 *
 * @param status  HTTP status code
 * @param message human-readable, safe to display on a guest's phone
 */
public record ApiError(int status, String message) {}
