package com.bharat.payflow.payment.bank;

import lombok.Getter;

/**
 * The bank could not give us an answer (timeout, 5xx, or our circuit breaker is open).
 * requestSent matters: if false, the bank never saw the request, so it is safe to fail the payment.
 * If true, the bank may have approved it, so we must NOT fail it; we mark it PROCESSING and reconcile later.
 */
@Getter
public class BankUnavailableException extends RuntimeException {
    private final boolean requestSent;

    public BankUnavailableException(String message, boolean requestSent) {
        super(message);
        this.requestSent = requestSent;
    }
}
