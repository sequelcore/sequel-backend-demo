package com.sequel.payments.application;

import com.sequel.payments.domain.CheckoutGateway;
import com.sequel.payments.domain.CheckoutRequest;
import com.sequel.payments.domain.HostedCheckout;
import com.sequel.payments.domain.PaymentLedger;

import java.util.Objects;

/**
 * Consumer API. Delivery is at least once; the receiver owns its business rules and deduplication.
 */
public final class Payments {
    private final CheckoutGateway gateway;
    private final PaymentLedger ledger;

    public Payments(CheckoutGateway gateway, PaymentLedger ledger) {
        this.gateway = Objects.requireNonNull(gateway, "gateway");
        this.ledger = Objects.requireNonNull(ledger, "ledger");
    }

    public HostedCheckout checkout(CheckoutRequest request) {
        var checkout = gateway.create(request);
        ledger.register(checkout, request.tenant(), request.payment());
        return checkout;
    }

    public PaymentLedger.Acceptance webhook(String payload, String signature) {
        return ledger.accept(gateway.verify(payload, signature));
    }

    public boolean deliverOne(PaymentLedger.Delivery receiver) throws Exception {
        return ledger.deliverOne(receiver);
    }
}
