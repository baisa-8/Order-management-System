package com.wholesale.oms.dao.jdbc;

import com.wholesale.oms.exception.ConcurrentUpdateException;
import com.wholesale.oms.exception.DataAccessException;
import com.wholesale.oms.exception.DuplicateEntityException;
import com.wholesale.oms.exception.NotFoundException;
import com.wholesale.oms.exception.ValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.SQLException;
import java.util.Locale;

/**
 * Translates low-level SQLException codes/SQLStates into domain exceptions.
 * Full SQL details are logged privately and never surfaced in user-facing messages.
 */
public final class SqlExceptionTranslator {

    private static final Logger log = LoggerFactory.getLogger(SqlExceptionTranslator.class);

    private SqlExceptionTranslator() {
    }

    public static RuntimeException translate(String operation, SQLException ex) {
        log.error("Database error during {} [sqlState={}, errorCode={}]: {}",
                operation, ex.getSQLState(), ex.getErrorCode(), ex.getMessage(), ex);

        String sqlState = ex.getSQLState() == null ? "" : ex.getSQLState();
        int code = ex.getErrorCode();
        String msg = ex.getMessage() == null ? "" : ex.getMessage().toLowerCase(Locale.ROOT);

        // MySQL 1062 / PostgreSQL 23505: unique constraint violation
        if (code == 1062 || "23505".equals(sqlState) || ("23000".equals(sqlState) && msg.contains("duplicate"))) {
            if (msg.contains("email")) {
                return new DuplicateEntityException("A customer with that email already exists", ex);
            }
            if (msg.contains("sku")) {
                return new DuplicateEntityException("A product with that SKU already exists", ex);
            }
            return new DuplicateEntityException("A record with the same unique identifier already exists", ex);
        }

        // MySQL 1451 / 1452 or FK constraint violation
        if (code == 1452 || "23503".equals(sqlState)) {
            return new NotFoundException("Referenced entity does not exist", ex);
        }
        if (code == 1451) {
            return new ValidationException("Record cannot be removed because other records reference it");
        }

        // Check constraint violation (MySQL 3819 / PG 23514)
        if (code == 3819 || "23514".equals(sqlState)) {
            return new ValidationException("Input violated a data integrity constraint");
        }

        // Deadlock or lock wait timeout (MySQL 1213 / 1205 / SQLState 40001)
        if (code == 1213 || code == 1205 || "40001".equals(sqlState)) {
            return new ConcurrentUpdateException("The operation conflicted with a concurrent update; please retry", ex);
        }

        return new DataAccessException("Unable to complete " + operation + " due to a database error", ex);
    }
}
