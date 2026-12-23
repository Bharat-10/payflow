package com.bharat.payflow.payment.payment;

/** PENDING_LEDGER -> PENDING_BANK -> COMMITTING -> SUCCEEDED, or COMPENSATING -> FAILED if the bank refuses. */
public enum RefundStatus {
    PENDING_LEDGER, PENDING_BANK, COMMITTING, COMPENSATING, SUCCEEDED, FAILED
}
