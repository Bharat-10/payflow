package com.bharat.payflow.webhook.delivery;

/** PENDING -> DELIVERED, or after the last failed attempt -> DEAD (dead letter). SKIPPED = no webhook URL set. */
public enum DeliveryStatus { PENDING, DELIVERED, DEAD, SKIPPED }
