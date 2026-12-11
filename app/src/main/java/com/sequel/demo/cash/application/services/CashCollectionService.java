package com.sequel.demo.cash.application.services;

import com.sequel.demo.cash.domain.CashAllocations;
import com.sequel.demo.cash.domain.CashBook;
import com.sequel.demo.cash.domain.CashCommands;

import org.springframework.transaction.support.TransactionOperations;

import java.util.Objects;

/** Product transaction boundary; callers must authorize tenant, actor and resources. */
public final class CashCollectionService {
    private final CashBook book;
    private final CashAllocations allocations;
    private final TransactionOperations transactions;

    public CashCollectionService(
            CashBook book, CashAllocations allocations, TransactionOperations transactions) {
        this.book = Objects.requireNonNull(book, "book");
        this.allocations = Objects.requireNonNull(allocations, "allocations");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    public boolean payCredit(CashCommands.CreditPayment payment) {
        return Boolean.TRUE.equals(
                transactions.execute(
                        status -> {
                            var receipt =
                                    new CashCommands.CashReceipt(
                                            payment.tenant(),
                                            payment.operation(),
                                            payment.actor(),
                                            "credit:" + payment.obligation(),
                                            payment.holder(),
                                            payment.currency(),
                                            payment.amount());
                            if (!book.recordReceipt(receipt)) {
                                return false;
                            }
                            allocations.allocate(payment);
                            return true;
                        }));
    }

    public boolean collectSale(CashCommands.CashReceipt receipt) {
        return Boolean.TRUE.equals(transactions.execute(status -> book.recordReceipt(receipt)));
    }

    public boolean handoff(CashCommands.Handoff handoff) {
        return Boolean.TRUE.equals(transactions.execute(status -> book.handoff(handoff)));
    }

    public boolean refundCreditPayment(CashCommands.Refund refund) {
        return Boolean.TRUE.equals(
                transactions.execute(
                        status -> {
                            if (!book.refund(refund)) {
                                return false;
                            }
                            allocations.reverse(refund);
                            return true;
                        }));
    }

    public boolean refundSale(CashCommands.Refund refund) {
        return Boolean.TRUE.equals(transactions.execute(status -> book.refund(refund)));
    }
}
