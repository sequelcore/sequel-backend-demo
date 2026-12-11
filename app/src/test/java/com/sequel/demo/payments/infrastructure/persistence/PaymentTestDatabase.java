package com.sequel.demo.payments.infrastructure.persistence;

import com.sequel.payments.infrastructure.persistence.PostgresPaymentStore;

import org.postgresql.ds.PGSimpleDataSource;

final class PaymentTestDatabase {
    private PaymentTestDatabase() {}

    static PostgresPaymentStore store(String url, String user, String password) {
        var source = new PGSimpleDataSource();
        source.setURL(url);
        source.setUser(user);
        source.setPassword(password);
        return new PostgresPaymentStore(source);
    }
}
