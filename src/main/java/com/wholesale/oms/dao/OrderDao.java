package com.wholesale.oms.dao;

import com.wholesale.oms.model.Order;
import com.wholesale.oms.model.OrderLine;
import com.wholesale.oms.model.OrderStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface OrderDao {

    Order insertOrder(long customerId, OrderStatus status, BigDecimal totalAmount, List<OrderLine> lines, Instant now);

    Optional<Order> findById(long id);

    Optional<Order> findByIdForUpdate(long id);

    List<Order> findAll();

    void updateStatus(long orderId, OrderStatus expectedCurrent, OrderStatus nextStatus, Instant now);
}
