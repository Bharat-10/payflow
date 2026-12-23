package com.bharat.payflow.payment.payment;

import com.bharat.payflow.payment.bank.BankClient;
import com.bharat.payflow.payment.bank.BankClient.BankAuthorization;
import com.bharat.payflow.payment.bank.BankRejectedException;
import com.bharat.payflow.payment.bank.BankUnavailableException;
import com.bharat.payflow.payment.common.ApiException;
import com.bharat.payflow.payment.events.LedgerCommand;
import com.bharat.payflow.payment.events.PaymentEvent;
import com.bharat.payflow.payment.events.Topics;
import com.bharat.payflow.payment.outbox.OutboxWriter;
import com.bharat.payflow.payment.payment.PaymentDtos.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

/** Bank calls happen outside DB transactions so a slow bank never holds pool connections. */
@Slf4j
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final BankClient bank;
    private final OutboxWriter outbox;
    private final TransactionTemplate tx;

    public PaymentService(PaymentRepository payments, RefundRepository refunds, BankClient bank, OutboxWriter outbox,
                          PlatformTransactionManager transactionManager) {
        this.payments = payments;
        this.refunds = refunds;
        this.bank = bank;
        this.outbox = outbox;
        this.tx = new TransactionTemplate(transactionManager);
    }


    public PaymentResponse create(String merchantId, CreatePaymentRequest req) {
        CardDetails card = req.card();
        if (!CardUtils.passesLuhn(card.number())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_card_number", "Card number is invalid");
        }
        if (CardUtils.isExpired(card.expMonth(), card.expYear(), YearMonth.now())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "card_expired", "Card has expired");
        }

        Payment created = Payment.newProcessing(newId("pay_"), merchantId, req.amount(), req.currency(),
                req.orderReference(), CardUtils.brand(card.number()), CardUtils.last4(card.number()));
        tx.executeWithoutResult(s -> payments.save(created));
        String paymentId = created.getId();

        BankAuthorization auth;
        try {
            auth = bank.authorize(new BankClient.AuthorizeRequest(paymentId, CardUtils.digitsOnly(card.number()),
                    card.expMonth(), card.expYear(), card.cvv(), req.amount()));
        } catch (BankUnavailableException e) {
            if (!e.isRequestSent()) {
                // breaker open: never reached the bank, safe to fail
                return PaymentResponse.from(applyAuthorization(paymentId, null, "bank_unavailable"));
            }
            // outcome unknown: leave PROCESSING for the reconciler
            log.warn("Bank did not answer for {}; leaving PROCESSING for reconciliation", paymentId);
            return PaymentResponse.from(load(paymentId));
        } catch (BankRejectedException e) {
            return PaymentResponse.from(applyAuthorization(paymentId, null, "bank_rejected"));
        }

        Payment payment = applyAuthorization(paymentId, auth, null);
        if (req.capture() && payment.getStatus() == PaymentStatus.AUTHORIZED) {
            return capture(merchantId, paymentId);
        }
        return PaymentResponse.from(payment);
    }

    /** Used by create() and the reconciler. */
    public Payment applyAuthorization(String paymentId, BankAuthorization auth, String failureReason) {
        return tx.execute(s -> {
            Payment p = load(paymentId);
            if (p.getStatus() != PaymentStatus.PROCESSING) {
                return p; // already resolved
            }
            if (auth != null && auth.approved()) {
                p.markAuthorized(auth.authCode());
                outbox.write(Topics.PAYMENT_EVENTS, p.getId(), PaymentEvent.of("payment.authorized", p));
            } else {
                p.markFailed(auth != null ? auth.declineReason() : failureReason);
                outbox.write(Topics.PAYMENT_EVENTS, p.getId(), PaymentEvent.of("payment.failed", p));
            }
            return payments.save(p);
        });
    }


    public PaymentResponse capture(String merchantId, String paymentId) {
        // @Version rejects a concurrent capture
        Payment payment = tx.execute(s -> {
            Payment p = loadForMerchant(merchantId, paymentId);
            p.startCapture();
            return payments.saveAndFlush(p);
        });

        try {
            bank.capture(paymentId, payment.getAmount());
        } catch (BankUnavailableException | BankRejectedException e) {
            tx.executeWithoutResult(s -> {
                Payment p = load(paymentId);
                p.cancelCapture();
                payments.save(p);
            });
            throw new ApiException(HttpStatus.BAD_GATEWAY, "capture_failed",
                    "The bank could not capture this payment right now. It is still AUTHORIZED; retry the capture.");
        }

        return PaymentResponse.from(markCaptured(paymentId));
    }

    public Payment markCaptured(String paymentId) {
        return tx.execute(s -> {
            Payment p = load(paymentId);
            p.markCaptured();
            outbox.write(Topics.PAYMENT_EVENTS, p.getId(), PaymentEvent.of("payment.captured", p));
            return payments.save(p);
        });
    }


    public RefundResponse refund(String merchantId, String paymentId, CreateRefundRequest req) {
        return tx.execute(s -> {
            Payment p = loadForMerchant(merchantId, paymentId);
            p.reserveRefund(req.amount()); // throws if over the refundable amount
            payments.save(p);

            Refund refund = Refund.pending(newId("rfnd_"), p, req.amount(), req.reason());
            refunds.save(refund);
            // saga step 1
            outbox.write(Topics.LEDGER_COMMANDS, refund.getId(), LedgerCommand.of(LedgerCommand.RESERVE_REFUND, refund));
            return RefundResponse.from(refund);
        });
    }


    public PaymentResponse get(String merchantId, String paymentId) {
        return PaymentResponse.from(loadForMerchant(merchantId, paymentId));
    }

    public List<PaymentResponse> recent(String merchantId) {
        return payments.findTop50ByMerchantIdOrderByCreatedAtDesc(merchantId).stream().map(PaymentResponse::from).toList();
    }

    public List<RefundResponse> refundsOf(String merchantId, String paymentId) {
        loadForMerchant(merchantId, paymentId);
        return refunds.findByPaymentIdOrderByCreatedAtAsc(paymentId).stream().map(RefundResponse::from).toList();
    }

    public RefundResponse getRefund(String merchantId, String refundId) {
        return refunds.findByIdAndMerchantId(refundId, merchantId).map(RefundResponse::from)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "refund_not_found", "No such refund"));
    }

    private Payment loadForMerchant(String merchantId, String paymentId) {
        return payments.findByIdAndMerchantId(paymentId, merchantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "payment_not_found", "No such payment"));
    }

    private Payment load(String paymentId) {
        return payments.findById(paymentId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "payment_not_found", "No such payment"));
    }

    private static String newId(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
    }
}
