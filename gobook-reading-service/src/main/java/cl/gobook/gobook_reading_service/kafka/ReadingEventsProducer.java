package cl.gobook.gobook_reading_service.kafka;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.LibraryEntryChanged;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.ReviewChanged;
import cl.gobook.gobook_reading_service.kafka.KafkaEventMessages.ReadingEvent;
import cl.gobook.gobook_reading_service.kafka.KafkaEventMessages.ReviewEvent;

/**
 * Productor Kafka de EP5. Publica DESPUÉS del commit (TransactionalEventListener):
 * nunca se emite un evento de un cambio revertido. Productor idempotente con
 * acks=all (application-kafka.properties). Un fallo de envío se registra con su
 * eventId (Transactional Outbox aplazado: deuda técnica documentada).
 */
@Component
@Profile("kafka")
public class ReadingEventsProducer {

    private static final Logger log = LoggerFactory.getLogger(ReadingEventsProducer.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final KafkaTopicsProperties topics;

    public ReadingEventsProducer(KafkaTemplate<String, Object> kafkaTemplate, KafkaTopicsProperties topics) {
        this.kafkaTemplate = kafkaTemplate;
        this.topics = topics;
    }

    @TransactionalEventListener
    public void onLibraryChange(LibraryEntryChanged change) {
        ReadingEvent event = new ReadingEvent(UUID.randomUUID(), change.type().name(), change.entryId(),
                change.userId(), change.bookId(), change.status(), change.occurredAt());
        send(topics.readingEvents().name(), change.userId().toString(), event, event.eventId(), event.type());
    }

    @TransactionalEventListener
    public void onReviewChange(ReviewChanged change) {
        ReviewEvent event = new ReviewEvent(UUID.randomUUID(), change.type().name(), change.reviewId(),
                change.userId(), change.bookId(), change.rating() == null ? null : change.rating().intValue(),
                change.occurredAt());
        send(topics.reviewEvents().name(), change.reviewId().toString(), event, event.eventId(), event.type());
    }

    CompletableFuture<SendResult<String, Object>> send(String topic, String key, Object event, UUID eventId,
            String type) {
        return kafkaTemplate.send(topic, key, event).whenComplete((result, error) -> {
            if (error != null) {
                log.error("Evento Kafka NO publicado: topic={} type={} eventId={} causa={}",
                        topic, type, eventId, error.getClass().getSimpleName());
            } else {
                log.info("Evento Kafka publicado: topic={} partition={} offset={} type={} eventId={}",
                        topic, result.getRecordMetadata().partition(), result.getRecordMetadata().offset(),
                        type, eventId);
            }
        });
    }
}
