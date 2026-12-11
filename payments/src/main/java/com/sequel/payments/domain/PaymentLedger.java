package com.sequel.payments.domain;

import java.util.UUID;

public interface PaymentLedger {
    enum Acceptance {
        APPLIED,
        DUPLICATE,
        UNRESOLVED
    }

    record Effect(UUID tenant, UUID payment) {
        public String key() {
            return tenant + ":" + payment + ":fulfill";
        }
    }

    interface Delivery {
        void send(Effect effect) throws Exception;
    }

    void register(HostedCheckout checkout, UUID tenant, UUID payment);

    Acceptance accept(ProviderPaymentEvent event);

    boolean deliverOne(Delivery delivery) throws Exception;
}
