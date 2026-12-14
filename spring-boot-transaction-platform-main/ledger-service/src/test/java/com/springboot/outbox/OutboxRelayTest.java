package com.springboot.outbox;

import org.apache.kafka.clients.producer.ProducerRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
public class OutboxRelayTest {

    @Mock
    private OutboxEventRepository repository;

    @Mock
    private KafkaTemplate<String, String> kafkaTemplate;

    @InjectMocks
    private OutboxRelay relay;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(relay, "topic", "ledger.journal-events");
        ReflectionTestUtils.setField(relay, "batchSize", 50);
    }

    private OutboxEvent event(String payload) {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        event.setAggregateId(UUID.randomUUID().toString());
        event.setEventType("JOURNAL_POSTED");
        event.setPayloadType("com.springboot.dto.events.JournalEvent");
        event.setPayload(payload);
        return event;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void publishPendingSendsEventsAndMarksThemPublished() {
        OutboxEvent first = event("{\"a\":1}");
        OutboxEvent second = event("{\"a\":2}");
        when(repository.lockNextBatch(anyInt())).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(any(ProducerRecord.class))).thenReturn(CompletableFuture.completedFuture(null));

        relay.publishPending();

        verify(kafkaTemplate, times(2)).send(any(ProducerRecord.class));
        assertNotNull(first.getPublishedAt());
        assertNotNull(second.getPublishedAt());
    }

    @Test
    @SuppressWarnings("unchecked")
    public void publishPendingStopsAtFirstFailureAndKeepsOrder() {
        OutboxEvent first = event("{\"a\":1}");
        OutboxEvent second = event("{\"a\":2}");
        when(repository.lockNextBatch(anyInt())).thenReturn(List.of(first, second));
        when(kafkaTemplate.send(any(ProducerRecord.class)))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker down")));

        relay.publishPending();

        verify(kafkaTemplate, times(1)).send(any(ProducerRecord.class));
        assertNull(first.getPublishedAt());
        assertNull(second.getPublishedAt());
        assertEquals("JOURNAL_POSTED", first.getEventType());
    }
}
