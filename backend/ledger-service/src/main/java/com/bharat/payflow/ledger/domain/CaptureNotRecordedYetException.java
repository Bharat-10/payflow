package com.bharat.payflow.ledger.domain;

/** RESERVE can overtake payment.captured (different topics); throwing makes Kafka retry the record. */
public class CaptureNotRecordedYetException extends RuntimeException {
    public CaptureNotRecordedYetException(String paymentId) {
        super("Capture for payment " + paymentId + " is not in the ledger yet; retrying");
    }
}
