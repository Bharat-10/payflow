package com.bharat.payflow.payment.bank;

import lombok.Getter;

/**
 * No answer from the bank (timeout, 5xx, or breaker open).
 * requestSent=false: the request never reached the bank, so failing the payment is safe.
 * requestSent=true: outcome unknown, leave it PROCESSING for the reconciler.
 */
@Getter
public class BankUnavailableException extends RuntimeException {
    private final boolean requestSent;

    public BankUnavailableException(String message, boolean requestSent) {
        super(message);
        this.requestSent = requestSent;
    }
}
