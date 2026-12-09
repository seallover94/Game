package com.sbvision.capture;

/** Raised when a frame source cannot deliver frames. */
public class CaptureException extends Exception {
    public CaptureException(String message) { super(message); }
    public CaptureException(String message, Throwable cause) { super(message, cause); }
}
