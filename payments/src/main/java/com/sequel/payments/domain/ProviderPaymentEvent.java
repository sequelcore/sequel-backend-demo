package com.sequel.payments.domain;

import java.util.Objects;

/** Provider-neutral input for the embedded payment integration. */
public record ProviderPaymentEvent(
        String provider,
        String account,
        String id,
        String reference,
        ReferenceKind kind,
        Outcome outcome,
        String relatedPaymentReference) {
    public enum ReferenceKind {
        CHECKOUT,
        PAYMENT
    }

    public enum Outcome {
        SUCCEEDED,
        FAILED,
        UNPAID
    }

    public ProviderPaymentEvent {
        requireText(provider, "provider");
        requireText(account, "account");
        requireText(id, "event id");
        requireText(reference, "reference");
        Objects.requireNonNull(kind, "reference kind");
        Objects.requireNonNull(outcome, "outcome");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " is required");
        }
    }
}
