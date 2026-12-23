package com.bharat.payflow.ledger.messaging;

/** Message shapes shared with payment-service (each service keeps its own copy; no shared library). */
public final class Messages {

    public static final String PAYMENT_EVENTS = "payment.events";
    public static final String LEDGER_COMMANDS = "ledger.commands";
    public static final String LEDGER_REPLIES = "ledger.replies";

    private Messages() {
    }

    public record PaymentEvent(String eventId, String type, String merchantId, String paymentId, String refundId,
                               long amount, String currency, String status, String reason, String occurredAt) {
    }

    public record LedgerCommand(String commandId, String type, String merchantId, String paymentId, String refundId,
                                long amount) {
    }

    public record LedgerReply(String commandId, String type, String refundId, String reason) {
    }
}
