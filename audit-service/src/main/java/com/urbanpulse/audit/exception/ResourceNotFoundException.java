package com.urbanpulse.audit.exception;

// Thrown when a requested audit resource does not exist. Mapped to 404 by GlobalExceptionHandler.
public class ResourceNotFoundException extends RuntimeException {

    public ResourceNotFoundException(String message) {
        super(message);
    }
}
