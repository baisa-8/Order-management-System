package com.wholesale.oms.exception;

/**
 * Thrown when available inventory is insufficient to fulfill an order line.
 */
public class OutOfStockException extends OmsException {
    public OutOfStockException(String message) {
        super(message);
    }

    public OutOfStockException(String message, Throwable cause) {
        super(message, cause);
    }
}
