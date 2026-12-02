package com.wholesale.oms.exception;

/**
 * Thrown when a requested entity (customer, product, order) does not exist.
 */
public class NotFoundException extends OmsException {
    public NotFoundException(String message) {
        super(message);
    }

    public NotFoundException(String message, Throwable cause) {
        super(message, cause);
    }
}
