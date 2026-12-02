package com.wholesale.oms.exception;

/**
 * Thrown when an order status transition violates the allowed lifecycle state machine.
 */
public class InvalidStatusTransitionException extends OmsException {
    public InvalidStatusTransitionException(String message) {
        super(message);
    }
}
