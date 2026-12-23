package com.bharat.payflow.ledger.domain;

import com.bharat.payflow.ledger.messaging.Messages;
import com.bharat.payflow.ledger.messaging.Messages.LedgerCommand;
import com.bharat.payflow.ledger.messaging.Messages.LedgerReply;
import com.bharat.payflow.ledger.messaging.Messages.PaymentEvent;
import com.bharat.payflow.ledger.outbox.OutboxWriter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    public static final String CAPTURE = "CAPTURE";

    private final LedgerAccountRepository accounts;
    private final JournalEntryRepository entries;
    private final PostingRepository postings;
    private final ProcessedCommandRepository processedCommands;
    private final OutboxWriter outbox;

    /** payment.captured -> credit the merchant. Idempotent: the event id is a UNIQUE source id. */
    @Transactional
    public void recordCapture(PaymentEvent event) {
        if (entries.existsBySourceId(event.eventId())) {
            return;
        }
        JournalEntry entry = new JournalEntry(event.eventId(), CAPTURE, event.merchantId(), event.paymentId(), null);
        post(entry, PostingRules.capture(event.merchantId(), event.amount()));
    }

    /** Handles one refund-saga step and queues the reply in the same transaction. */
    @Transactional
    public void handle(LedgerCommand cmd) {
        if (processedCommands.existsByCommandId(cmd.commandId())) {
            log.info("Duplicate command {} ignored", cmd.commandId());
            return;
        }
        String replyType;
        String reason = null;
        switch (cmd.type()) {
            case "RESERVE_REFUND" -> {
                if (!entries.existsByPaymentIdAndType(cmd.paymentId(), CAPTURE)) {
                    throw new CaptureNotRecordedYetException(cmd.paymentId());
                }
                long available = account(PostingRules.available(cmd.merchantId())).getBalance();
                if (available < cmd.amount()) {
                    replyType = "REJECTED";
                    reason = "insufficient_merchant_balance";
                } else {
                    post(entryFor(cmd, "REFUND_RESERVE"), PostingRules.reserveRefund(cmd.merchantId(), cmd.amount()));
                    replyType = "RESERVED";
                }
            }
            case "COMMIT_REFUND" -> {
                post(entryFor(cmd, "REFUND_COMMIT"), PostingRules.commitRefund(cmd.merchantId(), cmd.amount()));
                replyType = "COMMITTED";
            }
            case "RELEASE_REFUND" -> {
                post(entryFor(cmd, "REFUND_RELEASE"), PostingRules.releaseRefund(cmd.merchantId(), cmd.amount()));
                replyType = "RELEASED";
            }
            default -> throw new IllegalArgumentException("Unknown ledger command " + cmd.type());
        }
        processedCommands.save(new ProcessedCommand(cmd.commandId(), replyType));
        outbox.write(Messages.LEDGER_REPLIES, cmd.refundId(),
                new LedgerReply(cmd.commandId(), replyType, cmd.refundId(), reason));
    }

    private JournalEntry entryFor(LedgerCommand cmd, String type) {
        return new JournalEntry(cmd.commandId(), type, cmd.merchantId(), cmd.paymentId(), cmd.refundId());
    }

    private void post(JournalEntry entry, List<PostingRules.Line> lines) {
        if (!PostingRules.isBalanced(lines)) {
            throw new IllegalStateException("Refusing to post an unbalanced entry " + entry.getSourceId());
        }
        JournalEntry saved = entries.save(entry);
        for (PostingRules.Line line : lines) {
            LedgerAccount account = account(line.account());
            account.apply(line.direction(), line.amount());
            accounts.save(account); // @Version: a concurrent update to the same account fails and is retried
            postings.save(new Posting(saved.getId(), line.account(), line.direction(), line.amount()));
        }
    }

    private LedgerAccount account(String name) {
        return accounts.findByName(name).orElseGet(() -> accounts.save(new LedgerAccount(name)));
    }
}
