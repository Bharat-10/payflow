package com.bharat.payflow.payment.payment;

/**
 * Refund saga states:
 * PENDING_LEDGER (hold requested) -> PENDING_BANK (hold placed, bank called) -> COMMITTING -> SUCCEEDED
 *                \-> FAILED (merchant balance too low)       \-> COMPENSATING (bank refused, release hold) -> FAILED
 */
public enum RefundStatus {
    PENDING_LEDGER, PENDING_BANK, COMMITTING, COMPENSATING, SUCCEEDED, FAILED
}
