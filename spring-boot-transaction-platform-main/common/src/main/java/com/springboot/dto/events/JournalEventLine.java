package com.springboot.dto.events;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class JournalEventLine {
    private UUID accountId;
    private BigDecimal amount;
    private String entryType;
}
