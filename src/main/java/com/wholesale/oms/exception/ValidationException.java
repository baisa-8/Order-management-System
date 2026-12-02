package com.wholesale.oms.exception;

/**
 * Thrown when user or file input fails validation rules before reaching persistence.
 */
public class ValidationException extends OmsException {
    public ValidationException(String message) {
        super(message);
    }
}
