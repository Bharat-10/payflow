package com.bharat.payflow.payment.payment;

import com.bharat.payflow.payment.bank.BankClient;
import com.bharat.payflow.payment.bank.BankRejectedException;
import com.bharat.payflow.payment.bank.BankUnavailableException;
import com.bharat.payflow.payment.events.LedgerCommand;
import com.bharat.payflow.payment.events.LedgerReply;
import com.bharat.payflow.payment.events.PaymentEvent;
import com.bharat.payflow.payment.events.Topics;
import com.bharat.payflow.payment.outbox.OutboxWriter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

/**
 * Refund saga orchestrator: RESERVE (ledger) -> refund (bank) -> COMMIT (ledger).
 * A bank rejection is compensated with RELEASE. Handlers check the current state first,
 * so duplicate or late replies are no-ops.
 */
@Slf4j
@Component
public class RefundSaga {

    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final BankClient bank;
    private final OutboxWriter outbox;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate tx;

    public RefundSaga(RefundRepository refunds, PaymentRepository payments, BankClient bank, OutboxWriter outbox,
                      ObjectMapper objectMapper, PlatformTransactionManager transactionManager) {
        this.refunds = refunds;
        this.payments = payments;
        this.bank = bank;
        this.outbox = outbox;
        this.objectMapper = objectMapper;
        this.tx = new TransactionTemplate(transactionManager);
    }

    @KafkaListener(topics = Topics.LEDGER_REPLIES, groupId = "payment-service-refund-saga")
    public void onLedgerReply(String message) {
        LedgerReply reply = objectMapper.readValue(message, LedgerReply.class);
        switch (reply.type()) {
            case "RESERVED" -> onReserved(reply.refundId());
            case "REJECTED" -> finishFailed(reply.refundId(), RefundStatus.PENDING_LEDGER,
                    reply.reason() != null ? reply.reason() : "insufficient_merchant_balance");
            case "COMMITTED" -> finishSucceeded(reply.refundId());
            case "RELEASED" -> finishFailed(reply.refundId(), RefundStatus.COMPENSATING, "bank_refused_refund");
            default -> log.warn("Unknown ledger reply type {}", reply.type());
        }
    }

    /** Also called by the reconciler for refunds stuck in PENDING_BANK. */
    public void onReserved(String refundId) {
        Refund refund = tx.execute(s -> {
            Refund r = refunds.findById(refundId).orElseThrow();
            if (r.is(RefundStatus.PENDING_LEDGER)) {
                r.moveTo(RefundStatus.PENDING_BANK);
                return refunds.save(r);
            }
            return r;
        });
        if (!refund.is(RefundStatus.PENDING_BANK)) {
            return; // duplicate
        }
        try {
            bank.refund(refund.getId(), refund.getPaymentId(), refund.getAmount());
        } catch (BankUnavailableException e) {
            // unknown outcome: stay PENDING_BANK, the reconciler retries
            log.warn("Bank unavailable for refund {}; will retry", refundId);
            return;
        } catch (BankRejectedException e) {
            nextStep(refundId, RefundStatus.COMPENSATING, LedgerCommand.RELEASE_REFUND); // compensate
            return;
        }
        nextStep(refundId, RefundStatus.COMMITTING, LedgerCommand.COMMIT_REFUND);
    }

    /** Re-sends RESERVE when the ledger hasn't replied (it dedupes by command id). */
    public void resendReserve(String refundId) {
        tx.executeWithoutResult(s -> {
            Refund r = refunds.findById(refundId).orElseThrow();
            if (r.is(RefundStatus.PENDING_LEDGER)) {
                r.moveTo(RefundStatus.PENDING_LEDGER); // bump updatedAt
                refunds.save(r);
                outbox.write(Topics.LEDGER_COMMANDS, r.getId(), LedgerCommand.of(LedgerCommand.RESERVE_REFUND, r));
            }
        });
    }

    private void nextStep(String refundId, RefundStatus next, String command) {
        tx.executeWithoutResult(s -> {
            Refund r = refunds.findById(refundId).orElseThrow();
            if (!r.is(RefundStatus.PENDING_BANK)) {
                return;
            }
            r.moveTo(next);
            refunds.save(r);
            outbox.write(Topics.LEDGER_COMMANDS, r.getId(), LedgerCommand.of(command, r));
        });
    }

    private void finishSucceeded(String refundId) {
        tx.executeWithoutResult(s -> {
            Refund r = refunds.findById(refundId).orElseThrow();
            if (!r.is(RefundStatus.COMMITTING)) {
                return;
            }
            Payment p = payments.findById(r.getPaymentId()).orElseThrow();
            p.completeRefund(r.getAmount());
            r.moveTo(RefundStatus.SUCCEEDED);
            payments.save(p);
            refunds.save(r);
            outbox.write(Topics.PAYMENT_EVENTS, p.getId(), PaymentEvent.ofRefund("refund.succeeded", r, p));
        });
    }

    private void finishFailed(String refundId, RefundStatus expected, String reason) {
        tx.executeWithoutResult(s -> {
            Refund r = refunds.findById(refundId).orElseThrow();
            if (!r.is(expected)) {
                return;
            }
            Payment p = payments.findById(r.getPaymentId()).orElseThrow();
            p.releaseRefund(r.getAmount());
            r.fail(reason);
            payments.save(p);
            refunds.save(r);
            outbox.write(Topics.PAYMENT_EVENTS, p.getId(), PaymentEvent.ofRefund("refund.failed", r, p));
        });
    }
}
