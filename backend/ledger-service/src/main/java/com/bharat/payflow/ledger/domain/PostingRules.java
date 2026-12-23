package com.bharat.payflow.ledger.domain;

import java.util.List;

/**
 * Posting rules per business event. Accounts: bank_clearing, platform_fees,
 * merchant:{id}:available, merchant:{id}:refund_hold.
 */
public final class PostingRules {

    /** 200 bps = 2% */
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

    public static List<Line> capture(String merchantId, long amount) {
        long fee = fee(amount);
        return fee == 0
                ? List.of(new Line(bankClearing(), Direction.DEBIT, amount),
                          new Line(available(merchantId), Direction.CREDIT, amount))
                : List.of(new Line(bankClearing(), Direction.DEBIT, amount),
                          new Line(available(merchantId), Direction.CREDIT, amount - fee),
                          new Line(platformFees(), Direction.CREDIT, fee));
    }

    /** available -> refund_hold */
    public static List<Line> reserveRefund(String merchantId, long amount) {
        return List.of(new Line(available(merchantId), Direction.DEBIT, amount),
                       new Line(refundHold(merchantId), Direction.CREDIT, amount));
    }

    /** refund_hold -> bank_clearing */
    public static List<Line> commitRefund(String merchantId, long amount) {
        return List.of(new Line(refundHold(merchantId), Direction.DEBIT, amount),
                       new Line(bankClearing(), Direction.CREDIT, amount));
    }

    /** refund_hold -> available (compensation) */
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
