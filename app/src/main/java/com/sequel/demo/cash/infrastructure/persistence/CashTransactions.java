package com.sequel.demo.cash.infrastructure.persistence;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

final class CashTransactions {
    private CashTransactions() {}

    static void requireManagedConnection(JdbcTemplate jdbc) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.hasResource(jdbc.getDataSource())
                || !Boolean.TRUE.equals(
                        jdbc.execute(
                                (ConnectionCallback<Boolean>)
                                        connection -> !connection.getAutoCommit()))) {
            throw new IllegalStateException("Cash operations require the product transaction");
        }
    }
}
