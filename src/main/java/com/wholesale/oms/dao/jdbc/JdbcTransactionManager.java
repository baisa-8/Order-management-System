package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.dao.TransactionManager;
import com.wholesale.oms.exception.OmsException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Calendar;
import java.util.TimeZone;
import java.util.function.Supplier;

/**
 * ThreadLocal-backed JDBC transaction manager over a single HikariCP DataSource.
 */
public class JdbcTransactionManager implements TransactionManager {

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    private final DataSource dataSource;
    private final ThreadLocal<Connection> currentConnection = new ThreadLocal<>();

    public JdbcTransactionManager(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        Connection existing = currentConnection.get();
        if (existing != null) {
            return work.get();
        }

        Connection conn = null;
        boolean originalAutoCommit = true;
        int originalIsolation = Connection.TRANSACTION_REPEATABLE_READ;
        try {
            conn = dataSource.getConnection();
            originalAutoCommit = conn.getAutoCommit();
            originalIsolation = conn.getTransactionIsolation();
            conn.setTransactionIsolation(Connection.TRANSACTION_READ_COMMITTED);
            conn.setAutoCommit(false);
            currentConnection.set(conn);

            T result = work.get();
            conn.commit();
            return result;
        } catch (OmsException e) {
            rollbackQuietly(conn);
            throw e;
        } catch (SQLException e) {
            rollbackQuietly(conn);
            throw SqlExceptionTranslator.translate("transaction execution", e);
        } catch (RuntimeException e) {
            rollbackQuietly(conn);
            throw e;
        } finally {
            currentConnection.remove();
            if (conn != null) {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                    conn.setTransactionIsolation(originalIsolation);
                } catch (SQLException ignored) {
                    // Best-effort connection state restore before returning to pool
                }
                try {
                    conn.close();
                } catch (SQLException ignored) {
                    // Ignore close error on pool return
                }
            }
        }
    }

    public ConnectionHandle acquireConnection() throws SQLException {
        Connection txConn = currentConnection.get();
        if (txConn != null) {
            return new ConnectionHandle(txConn, true);
        }
        return new ConnectionHandle(dataSource.getConnection(), false);
    }

    public static Calendar utcCalendar() {
        return Calendar.getInstance(UTC);
    }

    public static void setInstant(PreparedStatement ps, int index, Instant instant) throws SQLException {
        ps.setTimestamp(index, Timestamp.from(instant), utcCalendar());
    }

    public static Instant getInstant(ResultSet rs, String column) throws SQLException {
        Timestamp ts = rs.getTimestamp(column, utcCalendar());
        return ts == null ? null : ts.toInstant();
    }

    private static void rollbackQuietly(Connection conn) {
        if (conn != null) {
            try {
                conn.rollback();
            } catch (SQLException ignored) {
                // Rollback failure already overshadowed by primary exception
            }
        }
    }

    public record ConnectionHandle(Connection connection, boolean managedByTransaction) implements AutoCloseable {
        @Override
        public void close() throws SQLException {
            if (!managedByTransaction && connection != null) {
                connection.close();
            }
        }
    }
}
