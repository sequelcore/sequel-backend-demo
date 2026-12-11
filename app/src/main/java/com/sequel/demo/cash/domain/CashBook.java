package com.sequel.demo.cash.domain;

/** Participates in the application's transaction; true means newly applied. */
public interface CashBook {
    boolean recordReceipt(CashCommands.CashReceipt receipt);

    boolean handoff(CashCommands.Handoff handoff);

    boolean refund(CashCommands.Refund refund);
}
