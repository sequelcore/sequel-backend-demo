package com.sequel.payments.domain;

/** Capability supported by the first adapter; subscriptions are a separate capability. */
public interface CheckoutGateway {
    HostedCheckout create(CheckoutRequest request);

    ProviderPaymentEvent verify(String payload, String signature);
}
