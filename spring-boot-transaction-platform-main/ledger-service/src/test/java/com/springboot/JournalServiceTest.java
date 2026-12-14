package com.springboot;

import com.springboot.dto.enums.JournalLineEntryType;
import com.springboot.dto.enums.JournalStatus;
import com.springboot.dto.events.JournalEvent;
import com.springboot.dto.exceptions.ConflictException;
import com.springboot.dto.exceptions.ResourceNotFoundException;
import com.springboot.dto.exceptions.ValidationException;
import com.springboot.dto.requests.ReversalRequest;
import com.springboot.dto.requests.TransferRequest;
import com.springboot.dto.response.AccountBalances;
import com.springboot.dto.response.AccountStatement;
import com.springboot.dto.response.JournalResponse;
import com.springboot.dto.response.StatementEntry;
import com.springboot.entity.Journal;
import com.springboot.entity.JournalLines;
import com.springboot.repository.JournalLineRepository;
import com.springboot.outbox.OutboxService;
import com.springboot.repository.JournalRepository;
import com.springboot.repository.StatementRepository;
import com.springboot.service.JournalService;
import com.springboot.service.JournalServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class JournalServiceTest {
    @Mock
    private JournalRepository journalRepository;

    @Mock
    private JournalLineRepository journalLineRepository;

    @Mock
    private StatementRepository statementRepository;

    @Mock
    private OutboxService outboxService;

    @InjectMocks
    private JournalServiceImpl journalService;

    @Test
    public void getAccountBalance() {
        UUID accountId = UUID.randomUUID();

        when(journalRepository.getAccountBalance(any(UUID.class))).thenReturn(BigDecimal.valueOf(100));

        AccountBalances accountBalancesTest = journalService.getAccountBalance(accountId);

        assertNotNull(accountBalancesTest);
        assertEquals(accountBalancesTest.getAccountId(), accountId);
        assertEquals(accountBalancesTest.getBalance(), BigDecimal.valueOf(100));
    }

    @Test
    public void createJournalTransfer() {
        String idempotencyKey = "7";
        UUID debitAccountId = UUID.randomUUID();
        UUID creditAccountId = UUID.randomUUID();
        TransferRequest transferRequest = new TransferRequest(
                debitAccountId,
                creditAccountId,
                BigDecimal.valueOf(100)
        );
        Journal posted = new Journal(idempotencyKey,
                "Transfer from " + transferRequest.getDebitAccountId() +
                        " to " + transferRequest.getCreditAccountId(),
                "POSTED");
        UUID postId = UUID.randomUUID();
        posted.setId(postId);

        when(journalRepository.findByIdempotencyKey(any(String.class))).thenReturn(Optional.empty());
        when(journalRepository.getAccountBalance(debitAccountId)).thenReturn(BigDecimal.valueOf(100));
        when(journalRepository.save(any(Journal.class))).thenReturn(posted);
        when(journalLineRepository.saveAll(anyList())).thenAnswer(
                invocation -> invocation.<List<JournalLines>>getArgument(0));

        JournalResponse journalResponse = journalService.createJournalTransfer(transferRequest, idempotencyKey);

        assertNotNull(journalResponse);
        assertEquals(journalResponse.getId(), postId);
        assertEquals(journalResponse.getReference(), posted.getReference());
        assertEquals(journalResponse.getJournalStatus(), JournalStatus.valueOf(posted.getStatus()));
        assertEquals(journalResponse.getJournalLineResponses().get(0).getAmount(), BigDecimal.valueOf(100));
        assertEquals(journalResponse.getJournalLineResponses().get(1).getAmount(), BigDecimal.valueOf(100));
        assertEquals(journalResponse.getJournalLineResponses().get(0).getAccountId(),
                transferRequest.getDebitAccountId());
        assertEquals(journalResponse.getJournalLineResponses().get(1).getAccountId(),
                transferRequest.getCreditAccountId());
        assertEquals(journalResponse.getJournalLineResponses().get(0).getEntryType(),
                JournalLineEntryType.DEBIT.toString());
        assertEquals(journalResponse.getJournalLineResponses().get(1).getEntryType(),
                JournalLineEntryType.CREDIT.toString());
    }

    @Test
    public void createJournalTransferRecordsPostedEvent() {
        UUID debitAccountId = UUID.randomUUID();
        UUID creditAccountId = UUID.randomUUID();
        TransferRequest transferRequest = new TransferRequest(debitAccountId, creditAccountId, BigDecimal.valueOf(100));
        Journal posted = new Journal("9", "Transfer", "POSTED");
        UUID postId = UUID.randomUUID();
        posted.setId(postId);

        when(journalRepository.findByIdempotencyKey("9")).thenReturn(Optional.empty());
        when(journalRepository.getAccountBalance(debitAccountId)).thenReturn(BigDecimal.valueOf(100));
        when(journalRepository.save(any(Journal.class))).thenReturn(posted);
        when(journalLineRepository.saveAll(anyList())).thenAnswer(
                invocation -> invocation.<List<JournalLines>>getArgument(0));

        journalService.createJournalTransfer(transferRequest, "9");

        ArgumentCaptor<JournalEvent> captor = ArgumentCaptor.forClass(JournalEvent.class);
        verify(outboxService).record(eq(postId.toString()), eq("JOURNAL_POSTED"), captor.capture());
        assertEquals(2, captor.getValue().getLines().size());
        assertEquals(postId, captor.getValue().getJournalId());
    }

    @Test
    public void reverseJournalPostsOffsettingLines() {
        UUID originalId = UUID.randomUUID();
        UUID reversalId = UUID.randomUUID();
        UUID debitAccountId = UUID.randomUUID();
        UUID creditAccountId = UUID.randomUUID();
        Journal original = new Journal("orig-key", "Transfer", "POSTED");
        original.setId(originalId);
        JournalLines debit = new JournalLines(originalId, debitAccountId, BigDecimal.valueOf(100), "DEBIT");
        JournalLines credit = new JournalLines(originalId, creditAccountId, BigDecimal.valueOf(100), "CREDIT");

        when(journalRepository.findByIdempotencyKey("rev-key")).thenReturn(Optional.empty());
        when(journalRepository.findById(originalId)).thenReturn(Optional.of(original));
        when(journalRepository.existsByReversesJournalId(originalId)).thenReturn(false);
        when(journalLineRepository.findByJournalId(originalId)).thenReturn(List.of(debit, credit));
        when(journalRepository.saveAndFlush(any(Journal.class))).thenAnswer(invocation -> {
            Journal journal = invocation.getArgument(0);
            journal.setId(reversalId);
            return journal;
        });
        when(journalLineRepository.saveAll(anyList())).thenAnswer(
                invocation -> invocation.<List<JournalLines>>getArgument(0));

        JournalResponse response = journalService.reverseJournal(originalId, new ReversalRequest("duplicate"), "rev-key");

        assertEquals(reversalId, response.getId());
        assertEquals(JournalStatus.POSTED, response.getJournalStatus());
        assertEquals(debitAccountId, response.getJournalLineResponses().get(0).getAccountId());
        assertEquals("CREDIT", response.getJournalLineResponses().get(0).getEntryType());
        assertEquals(creditAccountId, response.getJournalLineResponses().get(1).getAccountId());
        assertEquals("DEBIT", response.getJournalLineResponses().get(1).getEntryType());

        ArgumentCaptor<Journal> journalCaptor = ArgumentCaptor.forClass(Journal.class);
        verify(journalRepository).saveAndFlush(journalCaptor.capture());
        assertEquals(originalId, journalCaptor.getValue().getReversesJournalId());
        verify(outboxService).record(eq(reversalId.toString()), eq("JOURNAL_REVERSED"), any(JournalEvent.class));
    }

    @Test
    public void reverseJournalRejectsSecondReversal() {
        UUID originalId = UUID.randomUUID();
        Journal original = new Journal("orig-key", "Transfer", "POSTED");
        original.setId(originalId);

        when(journalRepository.findByIdempotencyKey("rev-key")).thenReturn(Optional.empty());
        when(journalRepository.findById(originalId)).thenReturn(Optional.of(original));
        when(journalRepository.existsByReversesJournalId(originalId)).thenReturn(true);

        assertThrows(ConflictException.class,
                () -> journalService.reverseJournal(originalId, new ReversalRequest(), "rev-key"));
        verify(journalRepository, never()).saveAndFlush(any(Journal.class));
    }

    @Test
    public void reverseJournalRejectsReversalOfReversal() {
        UUID reversalId = UUID.randomUUID();
        Journal reversal = new Journal("rev-key-1", "Reversal", "POSTED");
        reversal.setId(reversalId);
        reversal.setReversesJournalId(UUID.randomUUID());

        when(journalRepository.findByIdempotencyKey("rev-key-2")).thenReturn(Optional.empty());
        when(journalRepository.findById(reversalId)).thenReturn(Optional.of(reversal));

        assertThrows(ConflictException.class,
                () -> journalService.reverseJournal(reversalId, new ReversalRequest(), "rev-key-2"));
    }

    @Test
    public void reverseJournalFailsWhenJournalMissing() {
        UUID missingId = UUID.randomUUID();

        when(journalRepository.findByIdempotencyKey("rev-key")).thenReturn(Optional.empty());
        when(journalRepository.findById(missingId)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> journalService.reverseJournal(missingId, new ReversalRequest(), "rev-key"));
    }

    @Test
    public void reverseJournalReplaysExistingReversalForSameKey() {
        UUID originalId = UUID.randomUUID();
        UUID reversalId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        Journal reversal = new Journal("rev-key", "Reversal of " + originalId, "POSTED");
        reversal.setId(reversalId);
        reversal.setReversesJournalId(originalId);

        when(journalRepository.findByIdempotencyKey("rev-key")).thenReturn(Optional.of(reversal));
        when(journalRepository.getByJournalId(reversalId)).thenReturn(List.of(Map.of(
                "journal_id", reversalId,
                "reference", reversal.getReference(),
                "status", "POSTED",
                "journal_line_id", UUID.randomUUID(),
                "account_id", accountId,
                "amount", BigDecimal.valueOf(100),
                "entry_type", "CREDIT")));

        JournalResponse response = journalService.reverseJournal(originalId, new ReversalRequest(), "rev-key");

        assertEquals(reversalId, response.getId());
        verify(journalRepository, never()).saveAndFlush(any(Journal.class));
        verify(outboxService, never()).record(any(), any(), any());
    }

    @Test
    public void reverseJournalRejectsKeyUsedForDifferentJournal() {
        Journal reversal = new Journal("rev-key", "Reversal", "POSTED");
        reversal.setReversesJournalId(UUID.randomUUID());

        when(journalRepository.findByIdempotencyKey("rev-key")).thenReturn(Optional.of(reversal));

        assertThrows(ConflictException.class,
                () -> journalService.reverseJournal(UUID.randomUUID(), new ReversalRequest(), "rev-key"));
    }

    @Test
    public void getStatementComputesPagination() {
        UUID accountId = UUID.randomUUID();
        StatementEntry entry = new StatementEntry(UUID.randomUUID(), UUID.randomUUID(), Instant.now(), "Transfer",
                "CREDIT", BigDecimal.valueOf(100), BigDecimal.valueOf(100));

        when(statementRepository.countEntries(accountId, null, null, null)).thenReturn(120L);
        when(statementRepository.findEntries(accountId, null, null, null, 50, 50L)).thenReturn(List.of(entry));

        AccountStatement statement = journalService.getStatement(accountId, null, null, null, 1, 50);

        assertEquals(120L, statement.getTotalElements());
        assertEquals(3, statement.getTotalPages());
        assertEquals(1, statement.getPage());
        assertEquals(1, statement.getEntries().size());
    }

    @Test
    public void getStatementSkipsQueryWhenNoEntries() {
        UUID accountId = UUID.randomUUID();

        when(statementRepository.countEntries(accountId, null, null, "DEBIT")).thenReturn(0L);

        AccountStatement statement = journalService.getStatement(accountId, null, null,
                JournalLineEntryType.DEBIT, 0, 50);

        assertEquals(0, statement.getTotalPages());
        assertEquals(0, statement.getEntries().size());
        assertEquals("DEBIT", statement.getEntryType());
    }

    @Test
    public void getStatementValidatesArguments() {
        UUID accountId = UUID.randomUUID();
        Instant now = Instant.now();

        assertThrows(ValidationException.class, () -> journalService.getStatement(accountId, null, null, null, -1, 50));
        assertThrows(ValidationException.class, () -> journalService.getStatement(accountId, null, null, null, 0, 0));
        assertThrows(ValidationException.class, () -> journalService.getStatement(accountId, null, null, null, 0, 201));
        assertThrows(ValidationException.class,
                () -> journalService.getStatement(accountId, now, now.minusSeconds(60), null, 0, 50));
    }
}
