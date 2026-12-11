package com.sequel.demo.cash.domain;

/** Product-owned credit allocation policy, participating in the caller's transaction. */
public interface CashAllocations {
    void allocate(CashCommands.CreditPayment payment);

    void reverse(CashCommands.Refund refund);
}
