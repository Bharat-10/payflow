package com.bharat.payflow.bank;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Fake card network. Test cards (any future expiry, any 3-digit CVV):
 *   4111 1111 1111 1111  -> approved
 *   5555 5555 5555 4444  -> approved (Mastercard)
 *   4000 0000 0000 0002  -> declined: card_declined
 *   4000 0000 0000 9995  -> declined: insufficient_funds
 *   4000 0000 0000 0119  -> bank error (HTTP 500), to test PROCESSING + reconciliation
 * Every operation is idempotent by its reference, like a real acquirer.
 */
@RestController
@RequestMapping("/bank")
public class BankController {

    public record AuthorizeRequest(String reference, String cardNumber, int expMonth, int expYear, String cvv, long amount) {
    }

    public record Authorization(String reference, String status, String authCode, String declineReason, long amount,
                                long captured, long refunded) {
    }

    public record CaptureRequest(String reference, long amount) {
    }

    public record RefundRequest(String refundReference, String paymentReference, long amount) {
    }

    public record SimpleResult(String status, String message) {
    }

    private final Map<String, Authorization> authorizations = new ConcurrentHashMap<>();
    private final Map<String, Long> refunds = new ConcurrentHashMap<>();

    @Value("${bank.latency-ms:50}")
    private long latencyMs;

    @Value("${bank.failure-rate:0.0}")
    private double failureRate;

    @PostMapping("/authorize")
    public ResponseEntity<?> authorize(@RequestBody AuthorizeRequest req) {
        simulateNetwork();
        Authorization existing = authorizations.get(req.reference());
        if (existing != null) {
            return ResponseEntity.ok(existing);
        }
        String card = req.cardNumber().replaceAll("\\s", "");
        if (card.equals("4000000000000119") || randomFailure()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(new SimpleResult("error", "issuer unavailable"));
        }
        Authorization result = switch (card) {
            case "4000000000000002" -> new Authorization(req.reference(), "DECLINED", null, "card_declined", req.amount(), 0, 0);
            case "4000000000009995" -> new Authorization(req.reference(), "DECLINED", null, "insufficient_funds", req.amount(), 0, 0);
            default -> new Authorization(req.reference(), "APPROVED", authCode(), null, req.amount(), 0, 0);
        };
        authorizations.put(req.reference(), result);
        return ResponseEntity.ok(result);
    }

    @GetMapping("/authorizations/{reference}")
    public ResponseEntity<Authorization> get(@PathVariable String reference) {
        Authorization a = authorizations.get(reference);
        return a == null ? ResponseEntity.notFound().build() : ResponseEntity.ok(a);
    }

    @PostMapping("/capture")
    public ResponseEntity<?> capture(@RequestBody CaptureRequest req) {
        simulateNetwork();
        if (randomFailure()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new SimpleResult("error", "acquirer timeout"));
        }
        Authorization a = authorizations.get(req.reference());
        if (a == null || !a.status().equals("APPROVED") || req.amount() > a.amount()) {
            return ResponseEntity.status(422).body(new SimpleResult("rejected", "nothing to capture"));
        }
        // Idempotent: capturing twice leaves the captured amount unchanged.
        authorizations.put(a.reference(), new Authorization(a.reference(), a.status(), a.authCode(), null, a.amount(),
                req.amount(), a.refunded()));
        return ResponseEntity.ok(new SimpleResult("captured", a.reference()));
    }

    @PostMapping("/refund")
    public ResponseEntity<?> refund(@RequestBody RefundRequest req) {
        simulateNetwork();
        if (refunds.containsKey(req.refundReference())) {
            return ResponseEntity.ok(new SimpleResult("refunded", req.refundReference()));
        }
        if (randomFailure()) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(new SimpleResult("error", "acquirer timeout"));
        }
        Authorization a = authorizations.get(req.paymentReference());
        if (a == null || a.captured() - a.refunded() < req.amount()) {
            return ResponseEntity.status(422).body(new SimpleResult("rejected", "refund exceeds captured amount"));
        }
        refunds.put(req.refundReference(), req.amount());
        authorizations.put(a.reference(), new Authorization(a.reference(), a.status(), a.authCode(), null, a.amount(),
                a.captured(), a.refunded() + req.amount()));
        return ResponseEntity.ok(new SimpleResult("refunded", req.refundReference()));
    }

    private void simulateNetwork() {
        if (latencyMs <= 0) {
            return;
        }
        try {
            Thread.sleep(latencyMs);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean randomFailure() {
        return failureRate > 0 && ThreadLocalRandom.current().nextDouble() < failureRate;
    }

    private static String authCode() {
        return UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    }
}
