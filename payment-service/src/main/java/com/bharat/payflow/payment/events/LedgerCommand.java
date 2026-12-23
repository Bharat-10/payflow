package com.bharat.payflow.payment.events;

import com.bharat.payflow.payment.payment.Refund;

/** A saga step for the ledger. commandId is unique per step so the ledger can ignore duplicates. */
public record LedgerCommand(String commandId, String type, String merchantId, String paymentId, String refundId,
                            long amount) {

    public static final String RESERVE_REFUND = "RESERVE_REFUND";
    public static final String COMMIT_REFUND = "COMMIT_REFUND";
    public static final String RELEASE_REFUND = "RELEASE_REFUND";

    public static LedgerCommand of(String type, Refund r) {
        return new LedgerCommand(r.getId() + ":" + type, type, r.getMerchantId(), r.getPaymentId(), r.getId(), r.getAmount());
    }
}
