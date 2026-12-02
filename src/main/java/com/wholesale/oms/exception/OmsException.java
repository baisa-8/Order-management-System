package com.wholesale.oms.exception;

/**
 * Base runtime exception for all Wholesale OMS domain and persistence errors.
 */
public class OmsException extends RuntimeException {
    public OmsException(String message) {
        super(message);
    }

    public OmsException(String message, Throwable cause) {
        super(message, cause);
    }
}
