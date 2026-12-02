package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.PaymentDao;
import com.wholesale.oms.model.CardPayment;
import com.wholesale.oms.model.CashPayment;
import com.wholesale.oms.model.Payment;
import com.wholesale.oms.model.PaymentMethod;
import com.wholesale.oms.model.UpiPayment;

import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

public class JdbcPaymentDao implements PaymentDao {

    private final JdbcTransactionManager txManager;

    public JdbcPaymentDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public Payment insert(long orderId, PaymentMethod method, BigDecimal amount, Instant paidAt) {
        String sql = """
                INSERT INTO payments (order_id, payment_type, amount, reference_code, details, paid_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        String serializedDetails = serializeDetails(method);
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, orderId);
            ps.setString(2, method.type());
            ps.setBigDecimal(3, amount);
            ps.setString(4, method.referenceCode());
            ps.setString(5, serializedDetails);
            JdbcTransactionManager.setInstant(ps, 6, paidAt);
            ps.executeUpdate();

            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (!keys.next()) {
                    throw new SQLException("No generated key returned for payment insert");
                }
                return new Payment(keys.getLong(1), orderId, method, amount, paidAt);
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("recording payment", e);
        }
    }

    @Override
    public List<Payment> findByOrderId(long orderId) {
        String sql = """
                SELECT id, order_id, payment_type, amount, reference_code, details, paid_at
                FROM payments
                WHERE order_id = ?
                ORDER BY paid_at ASC, id ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                List<Payment> payments = new ArrayList<>();
                while (rs.next()) {
                    payments.add(mapRow(rs));
                }
                return payments;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("payment lookup", e);
        }
    }

    @Override
    public BigDecimal sumPaidForOrder(long orderId) {
        String sql = """
                SELECT COALESCE(SUM(amount), 0.00) AS total_paid
                FROM payments
                WHERE order_id = ?
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement ps = ch.connection().prepareStatement(sql)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    BigDecimal sum = rs.getBigDecimal("total_paid");
                    return sum != null ? sum : BigDecimal.ZERO;
                }
                return BigDecimal.ZERO;
            }
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("summing order payments", e);
        }
    }

    private static String serializeDetails(PaymentMethod method) {
        return switch (method) {
            case CashPayment cash -> cash.tenderedAmount().toPlainString();
            case CardPayment card -> card.cardBrand() + "|" + card.last4Digits();
            case UpiPayment upi -> upi.upiId();
        };
    }

    private static Payment mapRow(ResultSet rs) throws SQLException {
        String type = rs.getString("payment_type");
        BigDecimal amount = rs.getBigDecimal("amount");
        String ref = rs.getString("reference_code");
        String details = rs.getString("details");
        PaymentMethod method = deserializeMethod(type, ref, details, amount);
        return new Payment(
                rs.getLong("id"),
                rs.getLong("order_id"),
                method,
                amount,
                JdbcTransactionManager.getInstant(rs, "paid_at")
        );
    }

    private static PaymentMethod deserializeMethod(String type, String ref, String details, BigDecimal amount) {
        String safeDetails = details == null ? "" : details.trim();
        return switch (type) {
            case "CASH" -> {
                BigDecimal tendered = amount;
                if (!safeDetails.isEmpty()) {
                    try {
                        tendered = new BigDecimal(safeDetails);
                    } catch (NumberFormatException ignored) {
                        tendered = amount;
                    }
                }
                yield new CashPayment(ref, tendered);
            }
            case "CARD" -> {
                if (safeDetails.contains("|")) {
                    String[] parts = safeDetails.split("\\|", 2);
                    yield new CardPayment(parts[0], parts[1], ref);
                }
                String[] spaceParts = safeDetails.split("\\s+");
                String brand = spaceParts.length > 0 && !spaceParts[0].isEmpty() ? spaceParts[0] : "CARD";
                String digits = safeDetails.replaceAll("\\D", "");
                String last4 = digits.length() >= 4 ? digits.substring(digits.length() - 4) : "0000";
                yield new CardPayment(brand, last4, ref);
            }
            case "UPI" -> new UpiPayment(safeDetails, ref);
            default -> throw new IllegalStateException("Unsupported payment type stored in database: " + type);
        };
    }
}
