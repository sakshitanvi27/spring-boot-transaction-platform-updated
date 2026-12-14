package com.springboot.service;

import com.springboot.dto.enums.JournalLineEntryType;
import com.springboot.dto.requests.JournalRequest;
import com.springboot.dto.requests.ReversalRequest;
import com.springboot.dto.requests.TransferRequest;
import com.springboot.dto.response.AccountBalances;
import com.springboot.dto.response.AccountStatement;
import com.springboot.dto.response.JournalResponse;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface JournalService {
    JournalResponse createJournal(JournalRequest journalRequest, String idempotencyKey);

    AccountBalances getAccountBalance(UUID accountID);

    JournalResponse createJournalTransfer(TransferRequest transferRequest, String idempotencyKey);

    JournalResponse getByJournalId(UUID journalId);

    JournalResponse getByAccountId(UUID accountId);

    List<AccountBalances> getAllAccountBalance();

    List<UUID> getReconciliation();

    AccountStatement getStatement(UUID accountId, Instant from, Instant to, JournalLineEntryType type,
                                  int page, int size);

    JournalResponse reverseJournal(UUID journalId, ReversalRequest reversalRequest, String idempotencyKey);
}
