package com.bharat.payflow.payment.events;

/** type is one of RESERVED, REJECTED, COMMITTED, RELEASED. */
public record LedgerReply(String commandId, String type, String refundId, String reason) {
}
