package com.wholesale.oms.dao;

import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.PaymentMethod;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public interface PaymentDao {

    Payment insert(long orderId, PaymentMethod method, BigDecimal amount, Instant paidAt);

    List<Payment> findByOrderId(long orderId);

    BigDecimal sumPaidForOrder(long orderId);
}
