package com.sequel.payments.infrastructure.stripe;

import com.sequel.payments.domain.CheckoutGateway;
import com.sequel.payments.domain.CheckoutRequest;
import com.sequel.payments.domain.HostedCheckout;
import com.sequel.payments.domain.PaymentException;
import com.sequel.payments.domain.ProviderPaymentEvent;
import com.stripe.StripeClient;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Event;
import com.stripe.model.checkout.Session;
import com.stripe.net.RequestOptions;
import com.stripe.net.Webhook;
import com.stripe.param.checkout.SessionCreateParams;

import java.util.Locale;
import java.util.Objects;

/** Stripe adapter for one-time hosted Checkout. */
public final class StripeCheckoutGateway implements CheckoutGateway {
    private final StripeClient client;
    private final String secret;
    private final String account;

    public StripeCheckoutGateway(StripeClient client, String secret, String account) {
        if (secret == null || secret.isBlank() || account == null || account.isBlank()) {
            throw new IllegalArgumentException("Webhook secret and provider account are required");
        }
        this.secret = secret;
        this.account = account;
        this.client = Objects.requireNonNull(client, "client");
    }

    public HostedCheckout create(CheckoutRequest request) {
        var params =
                SessionCreateParams.builder()
                        .setMode(SessionCreateParams.Mode.PAYMENT)
                        .setClientReferenceId(request.operationKey())
                        .setSuccessUrl(request.successUrl().toString())
                        .setCancelUrl(request.cancelUrl().toString())
                        .addLineItem(
                                SessionCreateParams.LineItem.builder()
                                        .setQuantity(1L)
                                        .setPriceData(
                                                SessionCreateParams.LineItem.PriceData.builder()
                                                        .setCurrency(
                                                                request.currency()
                                                                        .toLowerCase(Locale.ROOT))
                                                        .setUnitAmount(request.minorAmount())
                                                        .setProductData(
                                                                com.stripe.param.checkout
                                                                        .SessionCreateParams
                                                                        .LineItem.PriceData
                                                                        .ProductData.builder()
                                                                        .setName(
                                                                                request
                                                                                        .description())
                                                                        .build())
                                                        .build())
                                        .build())
                        .build();
        try {
            var session =
                    client.v1()
                            .checkout()
                            .sessions()
                            .create(
                                    params,
                                    RequestOptions.builder()
                                            .setIdempotencyKey(request.operationKey())
                                            .build());
            return new HostedCheckout(
                    "stripe",
                    account,
                    session.getId(),
                    session.getPaymentIntent(),
                    session.getUrl());
        } catch (StripeException failure) {
            throw new PaymentException("Stripe Checkout creation failed", failure);
        }
    }

    public ProviderPaymentEvent verify(String payload, String signature) {
        Event event;
        try {
            event = Webhook.constructEvent(payload, signature, secret);
        } catch (SignatureVerificationException failure) {
            throw new PaymentException("Invalid Stripe signature", failure);
        }
        if (event.getAccount() != null && !account.equals(event.getAccount())) {
            throw new IllegalArgumentException("Unexpected provider account");
        }
        var object =
                event.getDataObjectDeserializer()
                        .getObject()
                        .orElseThrow(
                                () ->
                                        new IllegalArgumentException(
                                                "Incompatible provider event version"));
        if (!(object instanceof Session session) || !"payment".equals(session.getMode())) {
            throw new IllegalArgumentException("Only one-time Checkout sessions are supported");
        }
        if (session.getPaymentStatus() == null) {
            throw new IllegalArgumentException("Checkout payment status is required");
        }
        ProviderPaymentEvent.Outcome outcome =
                switch (event.getType()) {
                    case "checkout.session.completed" ->
                            switch (session.getPaymentStatus()) {
                                case "paid", "no_payment_required" ->
                                        ProviderPaymentEvent.Outcome.SUCCEEDED;
                                case "unpaid" -> ProviderPaymentEvent.Outcome.UNPAID;
                                default ->
                                        throw new IllegalArgumentException(
                                                "Unknown Checkout payment status");
                            };
                    case "checkout.session.async_payment_succeeded" -> {
                        if (!"paid".equals(session.getPaymentStatus())) {
                            throw new IllegalArgumentException(
                                    "Async success must contain a paid session");
                        }
                        yield ProviderPaymentEvent.Outcome.SUCCEEDED;
                    }
                    case "checkout.session.async_payment_failed" ->
                            ProviderPaymentEvent.Outcome.FAILED;
                    default -> throw new IllegalArgumentException("Unsupported Stripe event type");
                };
        return new ProviderPaymentEvent(
                "stripe",
                account,
                event.getId(),
                session.getId(),
                ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                outcome,
                session.getPaymentIntent());
    }
}
