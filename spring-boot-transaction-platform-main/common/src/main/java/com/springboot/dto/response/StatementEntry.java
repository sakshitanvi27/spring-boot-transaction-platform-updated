package com.springboot.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class StatementEntry {
    private UUID journalId;
    private UUID journalLineId;
    private Instant postedAt;
    private String reference;
    private String entryType;
    private BigDecimal amount;
    private BigDecimal runningBalance;
}
