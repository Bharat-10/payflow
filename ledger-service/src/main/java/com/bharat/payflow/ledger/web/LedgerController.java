package com.bharat.payflow.ledger.web;

import com.bharat.payflow.ledger.domain.LedgerAccount;
import com.bharat.payflow.ledger.domain.LedgerAccountRepository;
import com.bharat.payflow.ledger.domain.PostingRepository;
import com.bharat.payflow.ledger.domain.PostingRules;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Read-only views. Internal: in production this sits behind the private network. */
@RestController
@RequestMapping("/ledger")
@RequiredArgsConstructor
public class LedgerController {

    public record AccountView(String name, long balance) {
    }

    public record MerchantBalance(String merchantId, long available, long refundHold) {
    }

    public record VerifyResult(boolean consistent, long sumOfAllBalances, long totalDebits, long totalCredits,
                               long unbalancedEntries) {
    }

    private final LedgerAccountRepository accounts;
    private final PostingRepository postings;

    @GetMapping("/accounts")
    public List<AccountView> accounts() {
        return accounts.findAll().stream().map(a -> new AccountView(a.getName(), a.getBalance())).toList();
    }

    @GetMapping("/merchants/{merchantId}/balance")
    public MerchantBalance balance(@PathVariable String merchantId) {
        return new MerchantBalance(merchantId,
                accounts.findByName(PostingRules.available(merchantId)).map(LedgerAccount::getBalance).orElse(0L),
                accounts.findByName(PostingRules.refundHold(merchantId)).map(LedgerAccount::getBalance).orElse(0L));
    }

    /** The ledger's health check: all balances sum to 0 and every entry's debits equal its credits. */
    @GetMapping("/verify")
    public VerifyResult verify() {
        long sum = accounts.sumOfAllBalances();
        long debits = postings.totalDebits();
        long credits = postings.totalCredits();
        long unbalanced = postings.countUnbalancedEntries();
        return new VerifyResult(sum == 0 && debits == credits && unbalanced == 0, sum, debits, credits, unbalanced);
    }
}
