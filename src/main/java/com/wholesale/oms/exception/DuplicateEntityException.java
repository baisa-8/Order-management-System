package com.wholesale.oms.exception;

/**
 * Thrown when a unique constraint (such as customer email or product SKU) is violated.
 */
public class DuplicateEntityException extends OmsException {
    public DuplicateEntityException(String message) {
        super(message);
    }

    public DuplicateEntityException(String message, Throwable cause) {
        super(message, cause);
    }
}
