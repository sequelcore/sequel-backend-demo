package com.sequel.demo.payments.infrastructure.persistence;

import com.sequel.payments.domain.ProviderPaymentEvent;
import com.sequel.payments.infrastructure.persistence.PostgresPaymentStore;

// Test-only child process. Abrupt exit closes the DB connection without Java cleanup.
public class PaymentCrashProbe {
    public static void main(String[] args) throws Exception {
        var store =
                PaymentTestDatabase.store(
                        System.getenv("EVALUATION_DB_URL"),
                        System.getenv("EVALUATION_DB_USER"),
                        System.getenv("EVALUATION_DB_PASSWORD"));
        var event =
                new ProviderPaymentEvent(
                        "stripe",
                        "acct_a",
                        "evt_restart",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED,
                        null);
        switch (args[0]) {
            case "before-commit" -> {
                var connection = store.connect();
                connection.setAutoCommit(false);
                if (store.apply(connection, event) != PostgresPaymentStore.Acceptance.APPLIED)
                    throw new IllegalStateException("Expected a newly applied event");
                Runtime.getRuntime().halt(31);
            }
            case "after-commit" -> {
                if (store.accept(event) != PostgresPaymentStore.Acceptance.APPLIED)
                    throw new IllegalStateException("Expected a newly applied event");
                Runtime.getRuntime().halt(32);
            }
            case "after-effect" -> {
                store.deliverOne(
                        effect -> {
                            TestEffectReceiver.record(store, effect);
                            Runtime.getRuntime().halt(33);
                        });
                throw new IllegalStateException("Expected a pending effect");
            }
            default -> throw new IllegalArgumentException("Unknown test mode");
        }
    }
}
