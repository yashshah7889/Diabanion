package com.example.diabetes1.config;

/**
 * Thrown deliberately by services for known bad states (user not found, duplicate log, etc.).
 * Maps to HTTP 400 in GlobalExceptionHandler.
 * Unexpected exceptions (NullPointerException, etc.) remain RuntimeException and map to HTTP 500.
 */
public class AppException extends RuntimeException {
    public AppException(String message) {
        super(message);
    }
}
