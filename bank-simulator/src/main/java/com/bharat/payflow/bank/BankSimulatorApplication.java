package com.bharat.payflow.bank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Pretends to be two outside parties so the gateway can be tested end to end:
 * 1. an acquiring bank (/bank/**) that approves or declines cards, and
 * 2. a merchant's server (/test-merchant/**) that receives webhooks.
 * Latency and failure rates are configurable so retries, timeouts and the circuit breaker can be exercised.
 */
@SpringBootApplication
public class BankSimulatorApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankSimulatorApplication.class, args);
    }
}
