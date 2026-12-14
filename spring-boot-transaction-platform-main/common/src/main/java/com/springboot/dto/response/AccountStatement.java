package com.springboot.dto.response;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AccountStatement {
    private UUID accountId;
    private Instant from;
    private Instant to;
    private String entryType;
    private int page;
    private int size;
    private long totalElements;
    private int totalPages;
    private List<StatementEntry> entries;
}
