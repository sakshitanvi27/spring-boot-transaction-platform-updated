package com.springboot.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private static final String TYPE_ID_HEADER = "__TypeId__";

    private final OutboxEventRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Value("${outbox.topic:ledger.journal-events}")
    private String topic;

    @Value("${outbox.relay.batch-size:50}")
    private int batchSize;

    @Value("${outbox.retention-days:7}")
    private long retentionDays;

    @Scheduled(fixedDelayString = "${outbox.relay.delay-ms:1000}")
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = repository.lockNextBatch(batchSize);
        for (OutboxEvent event : events) {
            ProducerRecord<String, String> record =
                    new ProducerRecord<>(topic, event.getAggregateId(), event.getPayload());
            record.headers().add(TYPE_ID_HEADER, event.getPayloadType().getBytes(StandardCharsets.UTF_8));
            try {
                kafkaTemplate.send(record).get(5, TimeUnit.SECONDS);
                event.setPublishedAt(Instant.now());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (ExecutionException | TimeoutException ex) {
                log.warn("Failed to publish outbox event {}, will retry", event.getId(), ex);
                return;
            }
        }
    }

    @Scheduled(cron = "${outbox.cleanup.cron:0 0 3 * * *}")
    @Transactional
    public void purgePublished() {
        int removed = repository.deletePublishedBefore(Instant.now().minus(retentionDays, ChronoUnit.DAYS));
        log.info("Purged {} published outbox events", removed);
    }
}
