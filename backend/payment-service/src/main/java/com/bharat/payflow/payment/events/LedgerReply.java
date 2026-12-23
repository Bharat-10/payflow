package com.bharat.payflow.payment.events;

/** type: RESERVED, REJECTED, COMMITTED or RELEASED */
public record LedgerReply(String commandId, String type, String refundId, String reason) {
}
