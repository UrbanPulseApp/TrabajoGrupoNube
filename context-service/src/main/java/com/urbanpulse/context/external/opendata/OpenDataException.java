package com.urbanpulse.context.external.opendata;

public class OpenDataException extends RuntimeException {

    public OpenDataException(String message) {
        super(message);
    }

    public OpenDataException(String message, Throwable cause) {
        super(message, cause);
    }
}
