package com.sequel.payments.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.UUID;

final class CheckoutRequestTest {
    private final UUID tenant = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private final UUID payment = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @Test
    void operationIdentityIsStableAndCurrencyIsCanonical() {
        var request = command(13200L, "mxn", URI.create("https://example.test/success"));
        assertEquals("MXN", request.currency());
        assertEquals(
                "11111111-1111-1111-1111-111111111111:22222222-2222-2222-2222-222222222222:checkout",
                request.operationKey());
    }

    @Test
    void rejectsInvalidPriceCurrencyAndRedirect() {
        assertThrows(
                IllegalArgumentException.class,
                () -> command(0, "MXN", URI.create("https://example.test/success")));
        assertThrows(
                IllegalArgumentException.class,
                () -> command(1, "unknown", URI.create("https://example.test/success")));
        assertThrows(
                IllegalArgumentException.class,
                () -> command(1, "MXN", URI.create("http://example.test/success")));
    }

    private CheckoutRequest command(long amount, String currency, URI url) {
        return new CheckoutRequest(
                tenant,
                payment,
                amount,
                currency,
                "Tickets",
                url,
                URI.create("https://example.test/cancel"));
    }
}
