package com.wholesale.oms.dao;

import java.util.function.Supplier;

/**
 * Transaction boundary abstraction allowing services to execute atomic operations
 * without depending directly on JDBC Connection APIs.
 */
public interface TransactionManager {

    <T> T inTransaction(Supplier<T> work);

    default void inTransactionVoid(Runnable work) {
        inTransaction(() -> {
            work.run();
            return null;
        });
    }
}
