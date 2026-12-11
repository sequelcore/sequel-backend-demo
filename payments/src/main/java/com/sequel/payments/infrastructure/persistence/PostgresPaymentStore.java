package com.sequel.payments.infrastructure.persistence;

import com.sequel.payments.domain.HostedCheckout;
import com.sequel.payments.domain.PaymentException;
import com.sequel.payments.domain.PaymentLedger;
import com.sequel.payments.domain.ProviderPaymentEvent;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Objects;
import java.util.UUID;

import javax.sql.DataSource;

public final class PostgresPaymentStore implements PaymentLedger {
    private final DataSource source;

    public PostgresPaymentStore(DataSource source) {
        this.source = Objects.requireNonNull(source, "source");
    }

    public Connection connect() throws SQLException {
        return source.getConnection();
    }

    public void initializeSchema() throws SQLException {
        try (var c = connect();
                var s = c.createStatement()) {
            s.execute(
                    """
                    CREATE TABLE IF NOT EXISTS payment_mapping (
                        provider TEXT NOT NULL, account TEXT NOT NULL, session_ref TEXT NOT NULL,
                        intent_ref TEXT, tenant UUID NOT NULL, payment UUID NOT NULL,
                        state TEXT NOT NULL DEFAULT 'PENDING' CHECK (state IN ('PENDING','FAILED','SUCCEEDED')),
                        PRIMARY KEY(provider, account, session_ref),
                        UNIQUE(provider, account, intent_ref), UNIQUE(tenant, payment));
                    CREATE TABLE IF NOT EXISTS processed_event (
                        provider TEXT NOT NULL, account TEXT NOT NULL, event_id TEXT NOT NULL,
                        processed_at TIMESTAMPTZ NOT NULL DEFAULT now(),
                        PRIMARY KEY(provider, account, event_id));
                    CREATE TABLE IF NOT EXISTS pending_effect (
                        tenant UUID NOT NULL, payment UUID NOT NULL, delivered BOOLEAN NOT NULL DEFAULT false,
                        created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(tenant, payment),
                        FOREIGN KEY(tenant, payment) REFERENCES payment_mapping(tenant, payment));
                    CREATE INDEX IF NOT EXISTS pending_delivery ON pending_effect(created_at)
                        WHERE NOT delivered;
                    """);
        }
    }

    public void register(HostedCheckout checkout, UUID tenant, UUID payment) {
        String account = checkout.account(),
                session = checkout.sessionReference(),
                intent = checkout.paymentReference();
        try (var c = connect();
                var s =
                        c.prepareStatement(
                                "INSERT INTO"
                                    + " payment_mapping(provider,account,session_ref,intent_ref,tenant,payment)"
                                    + " VALUES (?,?,?,?,?,?) ON CONFLICT (tenant,payment) DO UPDATE"
                                    + " SET intent_ref=COALESCE(payment_mapping.intent_ref,EXCLUDED.intent_ref)"
                                    + " WHERE payment_mapping.provider=EXCLUDED.provider AND"
                                    + " payment_mapping.account=EXCLUDED.account AND"
                                    + " payment_mapping.session_ref=EXCLUDED.session_ref")) {
            s.setString(1, checkout.provider());
            s.setString(2, account);
            s.setString(3, session);
            s.setString(4, intent);
            s.setObject(5, tenant);
            s.setObject(6, payment);
            if (s.executeUpdate() != 1)
                throw new IllegalArgumentException("Operation already belongs to another Checkout");
        } catch (SQLException failure) {
            throw new PaymentException("Checkout mapping failed", failure);
        }
    }

    public Acceptance accept(ProviderPaymentEvent event) {
        try (var c = connect()) {
            c.setAutoCommit(false);
            try {
                var result = apply(c, event);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException failure) {
                c.rollback();
                throw failure;
            }
        } catch (SQLException failure) {
            throw new PaymentException("Payment persistence failed", failure);
        }
    }

    // The caller owns commit/rollback when composing this with another transaction.
    public Acceptance apply(Connection c, ProviderPaymentEvent event) throws SQLException {
        if (c.getAutoCommit()) throw new IllegalStateException("Transaction required");
        String referenceColumn =
                event.kind() == ProviderPaymentEvent.ReferenceKind.CHECKOUT
                        ? "session_ref"
                        : "intent_ref";
        UUID tenant;
        UUID payment;
        try (var s =
                c.prepareStatement(
                        "SELECT tenant,payment,intent_ref FROM payment_mapping WHERE provider=? AND"
                                + " account=? AND "
                                + referenceColumn
                                + "=? FOR UPDATE")) {
            s.setString(1, event.provider());
            s.setString(2, event.account());
            s.setString(3, event.reference());
            try (var r = s.executeQuery()) {
                if (!r.next()) return Acceptance.UNRESOLVED;
                tenant = r.getObject(1, UUID.class);
                payment = r.getObject(2, UUID.class);
                String existingIntent = r.getString(3);
                if (event.relatedPaymentReference() != null
                        && existingIntent != null
                        && !existingIntent.equals(event.relatedPaymentReference())) {
                    throw new IllegalArgumentException(
                            "Checkout is already bound to another payment reference");
                }
            }
        }
        if (event.kind() == ProviderPaymentEvent.ReferenceKind.CHECKOUT
                && event.relatedPaymentReference() != null) {
            try (var s =
                    c.prepareStatement(
                            "UPDATE payment_mapping SET intent_ref=? WHERE tenant=? AND payment=?"
                                    + " AND intent_ref IS NULL")) {
                s.setString(1, event.relatedPaymentReference());
                s.setObject(2, tenant);
                s.setObject(3, payment);
                s.executeUpdate();
            }
        }
        try (var s =
                c.prepareStatement(
                        "INSERT INTO processed_event(provider,account,event_id) VALUES (?,?,?) ON"
                                + " CONFLICT DO NOTHING")) {
            s.setString(1, event.provider());
            s.setString(2, event.account());
            s.setString(3, event.id());
            if (s.executeUpdate() == 0) return Acceptance.DUPLICATE;
        }
        if (event.outcome() != ProviderPaymentEvent.Outcome.UNPAID) {
            try (var s =
                    c.prepareStatement(
                            "UPDATE payment_mapping SET state=? WHERE tenant=? AND payment=? AND"
                                    + " state<>'SUCCEEDED'")) {
                s.setString(1, event.outcome().name());
                s.setObject(2, tenant);
                s.setObject(3, payment);
                s.executeUpdate();
            }
        }
        if (event.outcome() == ProviderPaymentEvent.Outcome.SUCCEEDED) {
            try (var s =
                    c.prepareStatement(
                            "INSERT INTO pending_effect(tenant,payment) VALUES (?,?) ON CONFLICT DO"
                                    + " NOTHING")) {
                s.setObject(1, tenant);
                s.setObject(2, payment);
                s.executeUpdate();
            }
        }
        return Acceptance.APPLIED;
    }

    public boolean deliverOne(Delivery delivery) throws Exception {
        try (var c = connect()) {
            c.setAutoCommit(false);
            try {
                Effect effect;
                try (var s =
                                c.prepareStatement(
                                        "SELECT tenant,payment FROM pending_effect WHERE NOT"
                                            + " delivered ORDER BY created_at,tenant,payment LIMIT"
                                            + " 1 FOR UPDATE SKIP LOCKED");
                        var r = s.executeQuery()) {
                    if (!r.next()) {
                        c.commit();
                        return false;
                    }
                    effect = new Effect(r.getObject(1, UUID.class), r.getObject(2, UUID.class));
                }
                delivery.send(effect);
                try (var s =
                        c.prepareStatement(
                                "UPDATE pending_effect SET delivered=true WHERE tenant=? AND"
                                        + " payment=?")) {
                    s.setObject(1, effect.tenant());
                    s.setObject(2, effect.payment());
                    s.executeUpdate();
                }
                c.commit();
                return true;
            } catch (Exception failure) {
                c.rollback();
                throw failure;
            }
        }
    }
}
