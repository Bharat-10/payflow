package com.bharat.payflow.ledger.domain;

import java.util.List;

/**
 * Which accounts move for each business event. Pure logic with no database, so it is easy to unit test
 * that every rule is balanced (total debits == total credits).
 *
 * Accounts:
 *   bank_clearing                 money the acquiring bank owes us / we owe it
 *   platform_fees                 our revenue
 *   merchant:{id}:available       what we owe the merchant (can be refunded or paid out)
 *   merchant:{id}:refund_hold     money set aside for refunds that are in progress
 */
public final class PostingRules {

    /** Platform fee in basis points: 200 = 2.00%. */
    public static final long FEE_BPS = 200;

    public record Line(String account, Direction direction, long amount) {
    }

    private PostingRules() {
    }

    public static String bankClearing() {
        return "bank_clearing";
    }

    public static String platformFees() {
        return "platform_fees";
    }

    public static String available(String merchantId) {
        return "merchant:" + merchantId + ":available";
    }

    public static String refundHold(String merchantId) {
        return "merchant:" + merchantId + ":refund_hold";
    }

    public static long fee(long amount) {
        return amount * FEE_BPS / 10_000;
    }

    /** Customer paid: the bank owes us `amount`; the merchant gets amount - fee; we keep the fee. */
    public static List<Line> capture(String merchantId, long amount) {
        long fee = fee(amount);
        return fee == 0
                ? List.of(new Line(bankClearing(), Direction.DEBIT, amount),
                          new Line(available(merchantId), Direction.CREDIT, amount))
                : List.of(new Line(bankClearing(), Direction.DEBIT, amount),
                          new Line(available(merchantId), Direction.CREDIT, amount - fee),
                          new Line(platformFees(), Direction.CREDIT, fee));
    }

    /** Saga step 1: move money from the merchant's available balance into a hold. */
    public static List<Line> reserveRefund(String merchantId, long amount) {
        return List.of(new Line(available(merchantId), Direction.DEBIT, amount),
                       new Line(refundHold(merchantId), Direction.CREDIT, amount));
    }

    /** Saga step 3: the bank refunded the customer; the held money leaves through the bank. */
    public static List<Line> commitRefund(String merchantId, long amount) {
        return List.of(new Line(refundHold(merchantId), Direction.DEBIT, amount),
                       new Line(bankClearing(), Direction.CREDIT, amount));
    }

    /** Compensation: the bank refused, so give the held money back to the merchant. */
    public static List<Line> releaseRefund(String merchantId, long amount) {
        return List.of(new Line(refundHold(merchantId), Direction.DEBIT, amount),
                       new Line(available(merchantId), Direction.CREDIT, amount));
    }

    public static boolean isBalanced(List<Line> lines) {
        long debits = lines.stream().filter(l -> l.direction() == Direction.DEBIT).mapToLong(Line::amount).sum();
        long credits = lines.stream().filter(l -> l.direction() == Direction.CREDIT).mapToLong(Line::amount).sum();
        return debits == credits;
    }
}
