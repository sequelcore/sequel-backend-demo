package com.sequel.payments.domain;

public record HostedCheckout(
        String provider,
        String account,
        String sessionReference,
        String paymentReference,
        String redirectUrl) {
    public HostedCheckout {
        if (provider == null
                || provider.isBlank()
                || account == null
                || account.isBlank()
                || sessionReference == null
                || sessionReference.isBlank()
                || redirectUrl == null
                || redirectUrl.isBlank())
            throw new IllegalArgumentException(
                    "Provider, account, session and redirect are required");
    }
}
