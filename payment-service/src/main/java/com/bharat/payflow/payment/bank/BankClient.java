package com.bharat.payflow.payment.bank;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * HTTP client for the acquiring bank, with timeouts and a circuit breaker.
 * Every call is idempotent on the bank side (keyed by our payment/refund id), which is what makes retries safe.
 */
@Component
public class BankClient {

    public record AuthorizeRequest(String reference, String cardNumber, int expMonth, int expYear, String cvv, long amount) {
    }

    public record BankAuthorization(String reference, String status, String authCode, String declineReason,
                                    long amount, long captured, long refunded) {
        public boolean approved() {
            return "APPROVED".equals(status);
        }
    }

    public record CaptureRequest(String reference, long amount) {
    }

    public record RefundRequest(String refundReference, String paymentReference, long amount) {
    }

    private final RestClient rest;
    private final SimpleCircuitBreaker breaker;

    public BankClient(@Value("${payflow.bank.base-url}") String baseUrl,
                      @Value("${payflow.bank.connect-timeout-ms:1000}") long connectTimeoutMs,
                      @Value("${payflow.bank.read-timeout-ms:3000}") long readTimeoutMs,
                      @Value("${payflow.bank.breaker.failure-threshold:5}") int failureThreshold,
                      @Value("${payflow.bank.breaker.open-seconds:10}") long openSeconds) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(connectTimeoutMs));
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.rest = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.breaker = new SimpleCircuitBreaker(failureThreshold, Duration.ofSeconds(openSeconds), Clock.systemUTC());
    }

    public BankAuthorization authorize(AuthorizeRequest request) {
        return call(() -> rest.post().uri("/bank/authorize")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(BankAuthorization.class));
    }

    public void capture(String reference, long amount) {
        call(() -> rest.post().uri("/bank/capture")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new CaptureRequest(reference, amount))
                .retrieve()
                .toBodilessEntity());
    }

    public void refund(String refundReference, String paymentReference, long amount) {
        call(() -> rest.post().uri("/bank/refund")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new RefundRequest(refundReference, paymentReference, amount))
                .retrieve()
                .toBodilessEntity());
    }

    /** Asks the bank what happened to a payment. Empty means the bank never received it. */
    public Optional<BankAuthorization> findAuthorization(String reference) {
        try {
            return Optional.ofNullable(call(() -> rest.get().uri("/bank/authorizations/{ref}", reference)
                    .retrieve()
                    .body(BankAuthorization.class)));
        } catch (BankRejectedException e) {
            if (e.getStatus() == 404) {
                return Optional.empty();
            }
            throw e;
        }
    }

    public SimpleCircuitBreaker.State breakerState() {
        return breaker.state();
    }

    private <T> T call(Supplier<T> action) {
        if (!breaker.allowRequest()) {
            throw new BankUnavailableException("Bank circuit breaker is open", false);
        }
        try {
            T result = action.get();
            breaker.recordSuccess();
            return result;
        } catch (HttpClientErrorException e) {
            breaker.recordSuccess(); // the bank is up; it just said no
            throw new BankRejectedException(e.getStatusCode().value(), e.getResponseBodyAsString());
        } catch (RestClientException e) {
            breaker.recordFailure();
            throw new BankUnavailableException(e.getMessage(), true);
        }
    }
}
