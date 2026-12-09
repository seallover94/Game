package com.sbvision.database;

/** Unchecked wrapper for SQL failures (callers decide whether to recover). */
public class DatabaseException extends RuntimeException {
    public DatabaseException(String message, Throwable cause) { super(message, cause); }
}
