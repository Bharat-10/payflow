package com.bharat.payflow.payment.payment;

/**
 * PROCESSING -> AUTHORIZED -> CAPTURING -> CAPTURED -> PARTIALLY_REFUNDED -> REFUNDED
 *      \-> FAILED                \-> back to AUTHORIZED if the bank capture fails
 * PROCESSING also covers "the bank timed out and we don't know yet"; the reconciler resolves it.
 */
public enum PaymentStatus {
    PROCESSING, AUTHORIZED, FAILED, CAPTURING, CAPTURED, PARTIALLY_REFUNDED, REFUNDED
}
