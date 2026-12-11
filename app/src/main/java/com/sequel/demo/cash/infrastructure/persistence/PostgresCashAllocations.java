package com.sequel.demo.cash.infrastructure.persistence;

import com.sequel.demo.cash.domain.CashAllocations;
import com.sequel.demo.cash.domain.CashCommands;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Objects;
import java.util.UUID;

/** Demo credit policy; the monetary book does not own these tables or rules. */
public final class PostgresCashAllocations implements CashAllocations {
    private final JdbcTemplate jdbc;

    public PostgresCashAllocations(JdbcTemplate jdbc) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        Objects.requireNonNull(jdbc.getDataSource(), "dataSource");
    }

    @Override
    public void allocate(CashCommands.CreditPayment payment) {
        CashTransactions.requireManagedConnection(jdbc);
        if (jdbc.update(
                        "UPDATE demo_cash_debt SET remaining=remaining-? WHERE tenant=? AND id=?"
                                + " AND currency=? AND remaining>=?",
                        payment.amount(),
                        payment.tenant(),
                        payment.obligation(),
                        payment.currency(),
                        payment.amount())
                != 1) {
            throw new IllegalArgumentException(
                    "Missing obligation or payment exceeds remaining debt");
        }
        jdbc.update(
                "INSERT INTO demo_cash_allocation(tenant,receipt,obligation,amount) VALUES"
                        + " (?,?,?,?)",
                payment.tenant(),
                payment.operation(),
                payment.obligation(),
                payment.amount());
    }

    @Override
    public void reverse(CashCommands.Refund refund) {
        CashTransactions.requireManagedConnection(jdbc);
        var obligations =
                jdbc.query(
                        "UPDATE demo_cash_allocation SET reversed=reversed+? WHERE tenant=? AND"
                                + " receipt=? AND amount-reversed>=? RETURNING obligation",
                        (row, index) -> row.getObject(1, UUID.class),
                        refund.amount(),
                        refund.tenant(),
                        refund.receipt(),
                        refund.amount());
        if (obligations.size() != 1) {
            throw new IllegalArgumentException("Missing credit allocation or excessive reversal");
        }
        if (jdbc.update(
                        "UPDATE demo_cash_debt SET remaining=remaining+? WHERE tenant=? AND id=?"
                                + " AND original-remaining>=?",
                        refund.amount(),
                        refund.tenant(),
                        obligations.getFirst(),
                        refund.amount())
                != 1) {
            throw new IllegalArgumentException("Refund exceeds obligation allocation");
        }
    }
}
