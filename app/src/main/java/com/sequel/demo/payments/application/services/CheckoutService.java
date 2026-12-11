package com.sequel.demo.payments.application.services;

import com.sequel.payments.application.Payments;
import com.sequel.payments.domain.CheckoutRequest;
import com.sequel.payments.domain.HostedCheckout;

import java.net.URI;
import java.util.Objects;
import java.util.UUID;

/**
 * Programmatic consumer example; callers supply authorized identity, never client-supplied prices.
 */
public final class CheckoutService {
    private final Payments payments;
    private final URI successUrl;
    private final URI cancelUrl;

    public CheckoutService(Payments payments, URI successUrl, URI cancelUrl) {
        this.payments = Objects.requireNonNull(payments, "payments");
        this.successUrl = Objects.requireNonNull(successUrl, "successUrl");
        this.cancelUrl = Objects.requireNonNull(cancelUrl, "cancelUrl");
    }

    public HostedCheckout start(UUID authorizedTenant, UUID payment) {
        return payments.checkout(
                new CheckoutRequest(
                        authorizedTenant,
                        payment,
                        13200L,
                        "MXN",
                        "Demo access",
                        successUrl,
                        cancelUrl));
    }
}
