package com.bharat.payflow.bank;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Local stand-in for the acquiring bank (/bank) and a merchant webhook endpoint (/test-merchant). */
@SpringBootApplication
public class BankSimulatorApplication {
    public static void main(String[] args) {
        SpringApplication.run(BankSimulatorApplication.class, args);
    }
}
