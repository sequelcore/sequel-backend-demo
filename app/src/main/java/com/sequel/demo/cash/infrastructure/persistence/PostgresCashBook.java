package com.sequel.demo.cash.infrastructure.persistence;

import com.sequel.demo.cash.domain.CashBook;
import com.sequel.demo.cash.domain.CashCommands;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;

public final class PostgresCashBook implements CashBook {
    private final JdbcTemplate jdbc;

    public PostgresCashBook(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        Objects.requireNonNull(jdbc.getDataSource(), "dataSource");
    }

    /** Explicit fresh-database bootstrap for this evaluation, not an upgrade mechanism. */
    public void initializeSchema() throws IOException {
        for (var resource :
                new String[] {
                    "pgledger/ulid-to-uuid.sql",
                    "pgledger/uuid-to-ulid.sql",
                    "pgledger/pgledger.sql",
                    "schema.sql"
                }) {
            jdbc.execute(
                    new ClassPathResource("db/cash/" + resource)
                            .getContentAsString(StandardCharsets.UTF_8));
        }
    }

    @Override
    public boolean recordReceipt(CashCommands.CashReceipt receipt) {
        var tenant = receipt.tenant();
        var request =
                String.join(
                        "|",
                        "RECEIPT",
                        receipt.actor().toString(),
                        receipt.reference(),
                        receipt.holder().toString(),
                        receipt.currency(),
                        Long.toString(receipt.amount()));
        if (!claim(
                tenant,
                receipt.operation(),
                receipt.actor(),
                "RECEIPT",
                receipt.currency(),
                receipt.amount(),
                null,
                request)) {
            return false;
        }
        var destination = holder(tenant, receipt.holder(), receipt.currency());
        var source = external(tenant, receipt.currency());
        jdbc.update(
                "INSERT INTO demo_cash_receipt(tenant,id,reference,holder,currency,amount) VALUES"
                        + " (?,?,?,?,?,?)",
                tenant,
                receipt.operation(),
                receipt.reference(),
                receipt.holder(),
                receipt.currency(),
                receipt.amount());
        transfer(
                source,
                destination,
                receipt.amount(),
                tenant,
                receipt.operation(),
                receipt.actor());
        return true;
    }

    @Override
    public boolean handoff(CashCommands.Handoff handoff) {
        var tenant = handoff.tenant();
        var request =
                String.join(
                        "|",
                        "HANDOFF",
                        handoff.actor().toString(),
                        handoff.sender().toString(),
                        handoff.receiver().toString(),
                        handoff.currency(),
                        Long.toString(handoff.claimed()),
                        Long.toString(handoff.accepted()));
        if (!claim(
                tenant,
                handoff.operation(),
                handoff.actor(),
                "HANDOFF",
                handoff.currency(),
                handoff.accepted(),
                handoff.claimed(),
                request)) {
            return false;
        }
        var source = holder(tenant, handoff.sender(), handoff.currency());
        var destination = holder(tenant, handoff.receiver(), handoff.currency());
        transfer(
                source,
                destination,
                handoff.accepted(),
                tenant,
                handoff.operation(),
                handoff.actor());
        return true;
    }

    @Override
    public boolean refund(CashCommands.Refund refund) {
        var tenant = refund.tenant();
        var request =
                String.join(
                        "|",
                        "REFUND",
                        refund.actor().toString(),
                        refund.receipt().toString(),
                        refund.holder().toString(),
                        refund.currency(),
                        Long.toString(refund.amount()));
        if (!claim(
                tenant,
                refund.operation(),
                refund.actor(),
                "REFUND",
                refund.currency(),
                refund.amount(),
                null,
                request)) {
            return false;
        }
        var source = holder(tenant, refund.holder(), refund.currency());
        var destination = external(tenant, refund.currency());
        if (jdbc.update(
                        "UPDATE demo_cash_receipt SET refunded=refunded+? WHERE tenant=? AND id=?"
                                + " AND currency=? AND amount-refunded>=?",
                        refund.amount(),
                        tenant,
                        refund.receipt(),
                        refund.currency(),
                        refund.amount())
                != 1) {
            throw new IllegalArgumentException("Missing receipt or excessive refund");
        }
        transfer(source, destination, refund.amount(), tenant, refund.operation(), refund.actor());
        return true;
    }

    private boolean claim(
            UUID tenant,
            UUID operation,
            UUID actor,
            String kind,
            String currency,
            long amount,
            Long claimed,
            String fingerprint) {
        CashTransactions.requireManagedConnection(jdbc);
        int inserted =
                jdbc.update(
                        "INSERT INTO"
                            + " demo_cash_operation(tenant,id,actor,kind,currency,amount,claimed,fingerprint)"
                            + " VALUES (?,?,?,?,?,?,?,?) ON CONFLICT (tenant,id) DO NOTHING",
                        tenant,
                        operation,
                        actor,
                        kind,
                        currency,
                        amount,
                        claimed,
                        fingerprint);
        if (inserted == 1) {
            return true;
        }
        var existing =
                jdbc.queryForObject(
                        "SELECT fingerprint FROM demo_cash_operation WHERE tenant=? AND id=?",
                        String.class,
                        tenant,
                        operation);
        if (!fingerprint.equals(existing)) {
            throw new IllegalArgumentException("Conflicting operation identity");
        }
        return false;
    }

    private String holder(UUID tenant, UUID id, String currency) {
        var accounts =
                jdbc.query(
                        "SELECT h.account FROM demo_cash_holder h JOIN pgledger_accounts a ON"
                            + " a.id=h.account WHERE h.tenant=? AND h.id=? AND h.kind='HOLDER' AND"
                            + " h.currency=? AND a.currency=?",
                        (row, index) -> row.getString(1),
                        tenant,
                        id,
                        currency,
                        currency);
        if (accounts.size() != 1) {
            throw new IllegalArgumentException("Holder is outside tenant/currency scope");
        }
        return accounts.getFirst();
    }

    private String external(UUID tenant, String currency) {
        var accounts =
                jdbc.query(
                        "SELECT h.account FROM demo_cash_holder h JOIN pgledger_accounts a ON"
                                + " a.id=h.account WHERE h.tenant=? AND h.kind='EXTERNAL' AND"
                                + " h.currency=? AND a.currency=?",
                        (row, index) -> row.getString(1),
                        tenant,
                        currency,
                        currency);
        if (accounts.size() != 1) {
            throw new IllegalArgumentException("Missing external counter-entry account");
        }
        return accounts.getFirst();
    }

    private void transfer(
            String source,
            String destination,
            long amount,
            UUID tenant,
            UUID operation,
            UUID actor) {
        jdbc.query(
                "SELECT id FROM"
                    + " pgledger_create_transfer(?,?,?,NULL,jsonb_build_object('tenant',?::text,'operation',?::text,'actor',?::text))",
                (row, index) -> row.getString(1),
                source,
                destination,
                amount,
                tenant.toString(),
                operation.toString(),
                actor.toString());
    }
}
