package com.bharat.payflow.ledger.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/** Remembers every saga command we handled (and our answer), so a redelivered command changes nothing. */
@Entity
@Table(name = "ledger_processed_commands")
@Getter
@NoArgsConstructor
public class ProcessedCommand {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String commandId;

    @Column(nullable = false, length = 16)
    private String replyType;

    @Column(nullable = false)
    private Instant processedAt;

    public ProcessedCommand(String commandId, String replyType) {
        this.commandId = commandId;
        this.replyType = replyType;
        this.processedAt = Instant.now();
    }
}
