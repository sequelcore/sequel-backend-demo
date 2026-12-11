package com.sequel.payments.domain;

import java.net.URI;
import java.util.Currency;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/** Application-authorized price and identity; this command is not an HTTP request. */
public record CheckoutRequest(
        UUID tenant,
        UUID payment,
        long minorAmount,
        String currency,
        String description,
        URI successUrl,
        URI cancelUrl) {
    public CheckoutRequest {
        Objects.requireNonNull(tenant, "tenant");
        Objects.requireNonNull(payment, "payment");
        if (minorAmount <= 0) throw new IllegalArgumentException("Amount must be positive");
        currency =
                Currency.getInstance(
                                Objects.requireNonNull(currency, "currency")
                                        .toUpperCase(Locale.ROOT))
                        .getCurrencyCode();
        if (description == null || description.isBlank())
            throw new IllegalArgumentException("Description is required");
        requireHttps(successUrl);
        requireHttps(cancelUrl);
    }

    public String operationKey() {
        return tenant + ":" + payment + ":checkout";
    }

    private static void requireHttps(URI uri) {
        if (uri == null
                || !"https".equals(uri.getScheme())
                || uri.getHost() == null
                || uri.getUserInfo() != null)
            throw new IllegalArgumentException(
                    "Redirect must be an absolute HTTPS URL without credentials");
    }
}
