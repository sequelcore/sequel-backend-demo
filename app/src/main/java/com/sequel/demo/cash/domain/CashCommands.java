package com.sequel.demo.cash.domain;

import java.util.Currency;
import java.util.Objects;
import java.util.UUID;

/** Authorized product commands; monetary amounts are integer minor units. */
public final class CashCommands {
    private CashCommands() {}

    /** Receipt linked to an authorized product reference, without debt-allocation policy. */
    public record CashReceipt(
            UUID tenant,
            UUID operation,
            UUID actor,
            String reference,
            UUID holder,
            String currency,
            long amount) {
        public CashReceipt {
            validate(currency, amount, tenant, operation, actor, holder);
            if (reference == null
                    || reference.isBlank()
                    || reference.length() > 200
                    || reference.contains("|")) {
                throw new IllegalArgumentException("Invalid product reference");
            }
        }
    }

    public record CreditPayment(
            UUID tenant,
            UUID operation,
            UUID actor,
            UUID obligation,
            UUID holder,
            String currency,
            long amount) {
        public CreditPayment {
            validate(currency, amount, tenant, operation, actor, obligation, holder);
        }
    }

    public record Handoff(
            UUID tenant,
            UUID operation,
            UUID actor,
            UUID sender,
            UUID receiver,
            String currency,
            long claimed,
            long accepted) {
        public Handoff {
            validate(currency, accepted, tenant, operation, actor, sender, receiver);
            if (claimed < accepted || sender.equals(receiver)) {
                throw new IllegalArgumentException("Invalid custody handoff");
            }
        }

        public long unresolved() {
            return claimed - accepted;
        }
    }

    public record Refund(
            UUID tenant,
            UUID operation,
            UUID actor,
            UUID receipt,
            UUID holder,
            String currency,
            long amount) {
        public Refund {
            validate(currency, amount, tenant, operation, actor, receipt, holder);
        }
    }

    private static void validate(String currency, long amount, UUID... identities) {
        for (var identity : identities) {
            Objects.requireNonNull(identity, "identity");
        }
        Currency.getInstance(Objects.requireNonNull(currency, "currency"));
        if (amount <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
    }
}
