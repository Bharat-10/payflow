package com.bharat.payflow.payment.payment;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PaymentTest {

    private Payment captured(long amount) {
        Payment p = Payment.newProcessing("pay_1", "mer_1", amount, "INR", "order-1", "VISA", "1111");
        p.markAuthorized("AUTH01");
        p.startCapture();
        p.markCaptured();
        return p;
    }

    @Test
    void happyPath_processingToCaptured() {
        Payment p = captured(10_000);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
        assertThat(p.getCapturedAmount()).isEqualTo(10_000);
    }

    @Test
    void cannotCapture_aFailedPayment() {
        Payment p = Payment.newProcessing("pay_1", "mer_1", 10_000, "INR", null, "VISA", "0002");
        p.markFailed("card_declined");
        assertThatThrownBy(p::startCapture).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cannotCaptureTwice() {
        Payment p = captured(10_000);
        assertThatThrownBy(p::startCapture).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void failedBankCapture_returnsToAuthorized_soItCanBeRetried() {
        Payment p = Payment.newProcessing("pay_1", "mer_1", 10_000, "INR", null, "VISA", "1111");
        p.markAuthorized("AUTH01");
        p.startCapture();
        p.cancelCapture();
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.AUTHORIZED);
    }

    @Test
    void cannotRefund_beforeCapture() {
        Payment p = Payment.newProcessing("pay_1", "mer_1", 10_000, "INR", null, "VISA", "1111");
        p.markAuthorized("AUTH01");
        assertThatThrownBy(() -> p.reserveRefund(100)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void pendingRefunds_countAgainstRefundableAmount() {
        Payment p = captured(10_000);
        p.reserveRefund(6_000);
        assertThat(p.refundableAmount()).isEqualTo(4_000);
        // A second refund that would make the total exceed the captured amount is refused,
        // even though the first refund hasn't finished yet.
        assertThatThrownBy(() -> p.reserveRefund(5_000)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void partialThenFullRefund_updatesStatus() {
        Payment p = captured(10_000);
        p.reserveRefund(4_000);
        p.completeRefund(4_000);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.PARTIALLY_REFUNDED);
        p.reserveRefund(6_000);
        p.completeRefund(6_000);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(p.refundableAmount()).isZero();
    }

    @Test
    void releasedRefund_freesTheAmountAgain() {
        Payment p = captured(10_000);
        p.reserveRefund(10_000);
        p.releaseRefund(10_000);
        assertThat(p.refundableAmount()).isEqualTo(10_000);
        assertThat(p.getStatus()).isEqualTo(PaymentStatus.CAPTURED);
    }

    @Test
    void amountMustBePositive() {
        assertThatThrownBy(() -> Payment.newProcessing("pay_1", "mer_1", 0, "INR", null, "VISA", "1111"))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
