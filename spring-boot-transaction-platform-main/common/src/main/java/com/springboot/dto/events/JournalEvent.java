package com.springboot.dto.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JournalEvent {
    private String eventType;
    private UUID journalId;
    private String reference;
    private UUID reversesJournalId;
    private String reason;
    private Instant occurredAt;
    private List<JournalEventLine> lines;
}
