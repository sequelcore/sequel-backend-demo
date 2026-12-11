package com.sequel.payments.domain;

/** Integration failures retain their cause for diagnostics, not for public HTTP serialization. */
public final class PaymentException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public PaymentException(String message, Throwable cause) {
        super(message, cause);
    }
}
