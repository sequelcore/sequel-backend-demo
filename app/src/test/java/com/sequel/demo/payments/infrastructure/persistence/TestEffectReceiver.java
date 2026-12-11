package com.sequel.demo.payments.infrastructure.persistence;

import com.sequel.payments.infrastructure.persistence.PostgresPaymentStore;

// Test-only receiver: a separate committed transaction models an external effect.
final class TestEffectReceiver {
    static void record(PostgresPaymentStore store, PostgresPaymentStore.Effect effect)
            throws Exception {
        try (var c = store.connect()) {
            c.setAutoCommit(false);
            try (var attempt =
                            c.prepareStatement(
                                    "INSERT INTO external_receipt(effect_key) VALUES (?)");
                    var effective =
                            c.prepareStatement(
                                    "INSERT INTO external_dedup(effect_key) VALUES (?) ON CONFLICT"
                                            + " DO NOTHING")) {
                attempt.setString(1, effect.key());
                attempt.executeUpdate();
                effective.setString(1, effect.key());
                effective.executeUpdate();
            }
            c.commit();
        }
    }
}
