package com.bharat.payflow.payment.payment;

/** PROCESSING also covers a bank timeout, until the reconciler resolves it. */
public enum PaymentStatus {
    PROCESSING, AUTHORIZED, FAILED, CAPTURING, CAPTURED, PARTIALLY_REFUNDED, REFUNDED
}
