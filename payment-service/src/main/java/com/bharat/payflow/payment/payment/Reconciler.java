package com.bharat.payflow.payment.payment;

import com.bharat.payflow.payment.bank.BankClient;
import com.bharat.payflow.payment.bank.BankClient.BankAuthorization;
import com.bharat.payflow.payment.bank.BankUnavailableException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Cleans up after crashes and timeouts by asking the bank what really happened.
 * - PROCESSING payments (bank timed out): approved at the bank -> AUTHORIZED; no record -> FAILED.
 * - CAPTURING payments (we crashed mid-capture): bank shows captured -> CAPTURED; otherwise back to AUTHORIZED.
 * - Refunds stuck in PENDING_BANK: retry the bank refund (idempotent on the bank side).
 * - Refunds stuck in PENDING_LEDGER: send the RESERVE command again (the ledger ignores duplicates).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Reconciler {

    private static final Duration STALE_AFTER = Duration.ofSeconds(30);

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final PaymentService paymentService;
    private final RefundSaga refundSaga;
    private final BankClient bank;

    @Scheduled(fixedDelayString = "${payflow.reconciler.interval-ms:15000}", initialDelay = 20_000)
    public void reconcile() {
        Instant cutoff = Instant.now().minus(STALE_AFTER);
        try {
            payments.findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(PaymentStatus.PROCESSING, cutoff)
                    .forEach(this::resolveProcessing);
            payments.findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(PaymentStatus.CAPTURING, cutoff)
                    .forEach(this::resolveCapturing);
            refunds.findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(RefundStatus.PENDING_BANK, cutoff)
                    .forEach(r -> refundSaga.onReserved(r.getId()));
            refunds.findTop50ByStatusAndUpdatedAtBeforeOrderByUpdatedAtAsc(RefundStatus.PENDING_LEDGER,
                            Instant.now().minus(Duration.ofMinutes(1)))
                    .forEach(r -> refundSaga.resendReserve(r.getId()));
        } catch (BankUnavailableException e) {
            log.info("Bank still unavailable, reconciliation will retry later");
        }
    }

    private void resolveProcessing(Payment p) {
        Optional<BankAuthorization> auth = bank.findAuthorization(p.getId());
        paymentService.applyAuthorization(p.getId(), auth.orElse(null), "bank_no_record");
        log.info("Reconciled PROCESSING payment {} -> {}", p.getId(), auth.map(BankAuthorization::status).orElse("NO_RECORD"));
    }

    private void resolveCapturing(Payment p) {
        Optional<BankAuthorization> auth = bank.findAuthorization(p.getId());
        if (auth.isPresent() && auth.get().captured() > 0) {
            paymentService.markCaptured(p.getId());
        } else {
            revertCapture(p.getId());
        }
    }

    private void revertCapture(String paymentId) {
        Payment p = payments.findById(paymentId).orElseThrow();
        if (p.getStatus() == PaymentStatus.CAPTURING) {
            p.cancelCapture();
            payments.save(p);
        }
    }
}
