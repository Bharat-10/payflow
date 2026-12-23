package com.bharat.payflow.ledger.domain;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostingRulesTest {

    @Test
    void capture_splitsAmountBetweenMerchantAndFee_andIsBalanced() {
        List<PostingRules.Line> lines = PostingRules.capture("mer_1", 10_000); // Rs 100.00
        assertThat(PostingRules.isBalanced(lines)).isTrue();
        assertThat(lines).contains(
                new PostingRules.Line("bank_clearing", Direction.DEBIT, 10_000),
                new PostingRules.Line("merchant:mer_1:available", Direction.CREDIT, 9_800),
                new PostingRules.Line("platform_fees", Direction.CREDIT, 200));
    }

    @Test
    void capture_tinyAmount_withZeroFee_isStillBalanced() {
        List<PostingRules.Line> lines = PostingRules.capture("mer_1", 10); // fee rounds down to 0
        assertThat(PostingRules.isBalanced(lines)).isTrue();
        assertThat(lines).hasSize(2);
    }

    @Test
    void everyRefundSagaStep_isBalanced() {
        assertThat(PostingRules.isBalanced(PostingRules.reserveRefund("mer_1", 500))).isTrue();
        assertThat(PostingRules.isBalanced(PostingRules.commitRefund("mer_1", 500))).isTrue();
        assertThat(PostingRules.isBalanced(PostingRules.releaseRefund("mer_1", 500))).isTrue();
    }

    @Test
    void reserveThenRelease_restoresMerchantBalance() {
        LedgerAccount available = new LedgerAccount("merchant:mer_1:available");
        LedgerAccount hold = new LedgerAccount("merchant:mer_1:refund_hold");
        available.apply(Direction.CREDIT, 9_800);

        apply(PostingRules.reserveRefund("mer_1", 3_000), available, hold);
        assertThat(available.getBalance()).isEqualTo(6_800);
        assertThat(hold.getBalance()).isEqualTo(3_000);

        apply(PostingRules.releaseRefund("mer_1", 3_000), available, hold);
        assertThat(available.getBalance()).isEqualTo(9_800);
        assertThat(hold.getBalance()).isZero();
    }

    @Test
    void account_rejectsNonPositivePostings() {
        LedgerAccount account = new LedgerAccount("x");
        assertThatThrownBy(() -> account.apply(Direction.CREDIT, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    private static void apply(List<PostingRules.Line> lines, LedgerAccount... accounts) {
        for (PostingRules.Line line : lines) {
            for (LedgerAccount a : accounts) {
                if (a.getName().equals(line.account())) {
                    a.apply(line.direction(), line.amount());
                }
            }
        }
    }
}
