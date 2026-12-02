package com.wholesale.oms.model;

/**
 * Request item specifying product ID and desired quantity when placing an order.
 */
public record OrderLineRequest(long productId, int quantity) {
}
