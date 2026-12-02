package com.wholesale.oms.exception;

/**
 * Wraps unexpected persistence failures translated from SQLException without exposing SQL to users.
 */
public class DataAccessException extends OmsException {
    public DataAccessException(String message, Throwable cause) {
        super(message, cause);
    }
}
