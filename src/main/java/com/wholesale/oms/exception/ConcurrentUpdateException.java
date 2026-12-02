package com.wholesale.oms.exception;

/**
 * Thrown when an optimistic locking version check detects a concurrent modification.
 */
public class ConcurrentUpdateException extends OmsException {
    public ConcurrentUpdateException(String message) {
        super(message);
    }

    public ConcurrentUpdateException(String message, Throwable cause) {
        super(message, cause);
    }
}
