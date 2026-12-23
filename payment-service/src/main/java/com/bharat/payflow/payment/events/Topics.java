package com.bharat.payflow.payment.events;

public final class Topics {
    /** Facts about payments and refunds. Consumed by ledger-service and webhook-service. */
    public static final String PAYMENT_EVENTS = "payment.events";
    /** Saga commands sent to the ledger (reserve / commit / release a refund). */
    public static final String LEDGER_COMMANDS = "ledger.commands";
    /** Ledger's answers to those commands. */
    public static final String LEDGER_REPLIES = "ledger.replies";

    private Topics() {
    }
}
