package com.bharat.payflow.ledger.domain;

/**
 * payment.captured and the refund's RESERVE command travel on different topics, so the RESERVE can
 * arrive first. Throwing makes Kafka's error handler retry a moment later instead of wrongly rejecting.
 */
public class CaptureNotRecordedYetException extends RuntimeException {
    public CaptureNotRecordedYetException(String paymentId) {
        super("Capture for payment " + paymentId + " is not in the ledger yet; retrying");
    }
}
