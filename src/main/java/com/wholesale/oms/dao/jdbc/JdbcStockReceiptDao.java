package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.StockReceiptDao;
import com.wholesale.oms.model.StockReceipt;
import com.wholesale.oms.model.StockReceiptLine;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class JdbcStockReceiptDao implements StockReceiptDao {

    private final JdbcTransactionManager txManager;

    public JdbcStockReceiptDao(JdbcTransactionManager txManager) {
        this.txManager = txManager;
    }

    @Override
    public StockReceipt insert(
            String sourceFile,
            int appliedLines,
            int rejectedLines,
            String receivedBy,
            Instant receivedAt,
            List<StockReceiptLine> lines
    ) {
        String headerSql = """
                INSERT INTO stock_receipts (source_file, applied_lines, rejected_lines, received_by, received_at)
                VALUES (?, ?, ?, ?, ?)
                """;
        String lineSql = """
                INSERT INTO stock_receipt_lines (receipt_id, product_id, quantity, reference)
                VALUES (?, ?, ?, ?)
                """;
        try (var ch = txManager.acquireConnection()) {
            long receiptId;
            try (PreparedStatement ps = ch.connection().prepareStatement(headerSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, sourceFile);
                ps.setInt(2, appliedLines);
                ps.setInt(3, rejectedLines);
                ps.setString(4, receivedBy);
                JdbcTransactionManager.setInstant(ps, 5, receivedAt);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (!keys.next()) {
                        throw new SQLException("No generated key returned for stock receipt insert");
                    }
                    receiptId = keys.getLong(1);
                }
            }

            List<StockReceiptLine> savedLines = new ArrayList<>();
            if (!lines.isEmpty()) {
                try (PreparedStatement lps = ch.connection().prepareStatement(lineSql, Statement.RETURN_GENERATED_KEYS)) {
                    for (StockReceiptLine line : lines) {
                        lps.setLong(1, receiptId);
                        lps.setLong(2, line.productId());
                        lps.setInt(3, line.quantity());
                        lps.setString(4, line.reference());
                        lps.addBatch();
                    }
                    lps.executeBatch();
                    try (ResultSet keys = lps.getGeneratedKeys()) {
                        for (StockReceiptLine line : lines) {
                            Long lineId = keys.next() ? keys.getLong(1) : null;
                            savedLines.add(new StockReceiptLine(lineId, receiptId, line.productId(), line.sku(),
                                    line.quantity(), line.reference()));
                        }
                    }
                }
            }
            return new StockReceipt(receiptId, sourceFile, appliedLines, rejectedLines, receivedBy, receivedAt, savedLines);
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("saving stock receipt", e);
        }
    }

    @Override
    public List<StockReceipt> findRecent(int limit) {
        String headerSql = """
                SELECT id, source_file, applied_lines, rejected_lines, received_by, received_at
                FROM stock_receipts
                ORDER BY received_at DESC, id DESC
                LIMIT ?
                """;
        String linesSql = """
                SELECT srl.id, srl.receipt_id, srl.product_id, p.sku, srl.quantity, srl.reference
                FROM stock_receipt_lines srl
                JOIN products p ON p.id = srl.product_id
                WHERE srl.receipt_id = ?
                ORDER BY srl.id ASC
                """;
        try (var ch = txManager.acquireConnection();
             PreparedStatement hps = ch.connection().prepareStatement(headerSql)) {
            hps.setInt(1, limit);
            Map<Long, StockReceipt> headers = new LinkedHashMap<>();
            try (ResultSet hrs = hps.executeQuery()) {
                while (hrs.next()) {
                    long id = hrs.getLong("id");
                    List<StockReceiptLine> lines = new ArrayList<>();
                    try (PreparedStatement lps = ch.connection().prepareStatement(linesSql)) {
                        lps.setLong(1, id);
                        try (ResultSet lrs = lps.executeQuery()) {
                            while (lrs.next()) {
                                lines.add(new StockReceiptLine(
                                        lrs.getLong("id"),
                                        lrs.getLong("receipt_id"),
                                        lrs.getLong("product_id"),
                                        lrs.getString("sku"),
                                        lrs.getInt("quantity"),
                                        lrs.getString("reference")
                                ));
                            }
                        }
                    }
                    headers.put(id, new StockReceipt(
                            id,
                            hrs.getString("source_file"),
                            hrs.getInt("applied_lines"),
                            hrs.getInt("rejected_lines"),
                            hrs.getString("received_by"),
                            JdbcTransactionManager.getInstant(hrs, "received_at"),
                            lines
                    ));
                }
            }
            return List.copyOf(headers.values());
        } catch (SQLException e) {
            throw SqlExceptionTranslator.translate("listing stock receipts", e);
        }
    }
}
