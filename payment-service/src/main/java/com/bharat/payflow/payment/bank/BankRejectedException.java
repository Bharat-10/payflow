package com.bharat.payflow.payment.bank;

import lombok.Getter;

/** The bank answered with a 4xx: it is up, but it refused this request. */
@Getter
public class BankRejectedException extends RuntimeException {
    private final int status;

    public BankRejectedException(int status, String message) {
        super(message);
        this.status = status;
    }
}
