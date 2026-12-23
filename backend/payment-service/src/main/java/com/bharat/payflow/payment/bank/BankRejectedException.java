package com.bharat.payflow.payment.bank;

import lombok.Getter;

@Getter
public class BankRejectedException extends RuntimeException {
    private final int status;

    public BankRejectedException(int status, String message) {
        super(message);
        this.status = status;
    }
}
