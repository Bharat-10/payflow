package com.bharat.payflow.payment.payment;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.assertj.core.api.Assertions.assertThat;

class CardUtilsTest {

    @Test
    void luhn_acceptsValidTestCards() {
        assertThat(CardUtils.passesLuhn("4111 1111 1111 1111")).isTrue();
        assertThat(CardUtils.passesLuhn("5555-5555-5555-4444")).isTrue();
        assertThat(CardUtils.passesLuhn("4000000000000002")).isTrue();
    }

    @Test
    void luhn_rejectsTyposAndGarbage() {
        assertThat(CardUtils.passesLuhn("4111111111111112")).isFalse();
        assertThat(CardUtils.passesLuhn("abcd")).isFalse();
        assertThat(CardUtils.passesLuhn("")).isFalse();
        assertThat(CardUtils.passesLuhn(null)).isFalse();
    }

    @Test
    void brandAndLast4() {
        assertThat(CardUtils.brand("4111111111111111")).isEqualTo("VISA");
        assertThat(CardUtils.brand("5555555555554444")).isEqualTo("MASTERCARD");
        assertThat(CardUtils.last4("4111 1111 1111 1234")).isEqualTo("1234");
    }

    @Test
    void expiry() {
        YearMonth now = YearMonth.of(2026, 12);
        assertThat(CardUtils.isExpired(11, 2026, now)).isTrue();
        assertThat(CardUtils.isExpired(12, 2026, now)).isFalse();
        assertThat(CardUtils.isExpired(1, 2030, now)).isFalse();
    }

    @Test
    void cardDetails_toString_neverLeaksTheNumberOrCvv() {
        PaymentDtos.CardDetails card = new PaymentDtos.CardDetails("4111111111111111", 12, 2030, "123");
        assertThat(card.toString()).doesNotContain("4111111111111111").doesNotContain("123").contains("1111");
    }
}
