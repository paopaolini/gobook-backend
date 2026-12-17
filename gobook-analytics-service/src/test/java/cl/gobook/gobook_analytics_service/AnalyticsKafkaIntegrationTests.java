package cl.gobook.gobook_analytics_service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import cl.gobook.gobook_analytics_service.service.AnalyticsService;

/**
 * Servicio completo con broker Kafka embebido (1 nodo, réplicas 1): consumo por
 * grupos, deserialización JSON tipada, validación, idempotencia y DLT.
 * La verificación contra el clúster real de 3 brokers es funcional.
 */
@SpringBootTest(properties = {
        "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}",
        "gobook.analytics.dead-letter-replicas=1",
        "gobook.analytics.retry-interval-ms=100"
})
@EmbeddedKafka(partitions = 3, topics = {"gobook.reading.events", "gobook.review.events"})
class AnalyticsKafkaIntegrationTests {

    @Autowired
    private EmbeddedKafkaBroker broker;

    @Autowired
    private AnalyticsService analytics;

    private KafkaTemplate<String, String> raw() {
        Map<String, Object> props = KafkaTestUtils.producerProps(broker.getBrokersAsString());
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props, new StringSerializer(),
                new StringSerializer()));
    }

    private static void await(Supplier<Boolean> condition) throws InterruptedException {
        for (int i = 0; i < 150 && !condition.get(); i++) {
            Thread.sleep(100);
        }
        assertThat(condition.get()).isTrue();
    }

    private ConsumerRecord<String, String> dltRecord(String dlt) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(broker, "test-" + UUID.randomUUID(), false);
        props.put("auto.offset.reset", "earliest");
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(),
                new StringDeserializer()).createConsumer()) {
            // Los DLT los crea el servicio (NewTopic), no la anotación: suscripción directa.
            consumer.subscribe(java.util.List.of(dlt));
            return KafkaTestUtils.getSingleRecord(consumer, dlt, Duration.ofSeconds(15));
        }
    }

    private static String readingJson(UUID eventId) {
        return "{\"eventId\":\"" + eventId + "\",\"type\":\"LIBRARY_ENTRY_ADDED\",\"entryId\":\"" + UUID.randomUUID()
                + "\",\"userId\":\"" + UUID.randomUUID() + "\",\"bookId\":\"" + UUID.randomUUID()
                + "\",\"status\":\"WANT_TO_READ\",\"occurredAt\":\"" + Instant.now() + "\"}";
    }

    @Test
    void validEventsAreConsumedOnceAndInvalidOnesGoToDeadLetterTopics() throws Exception {
        UUID eventId = UUID.randomUUID();
        String json = readingJson(eventId);
        long before = analytics.eventsOfType("LIBRARY_ENTRY_ADDED");

        // Válido + duplicado (mismo eventId): se aplica una sola vez.
        raw().send("gobook.reading.events", "user-1", json).get();
        raw().send("gobook.reading.events", "user-1", json).get();
        await(() -> analytics.eventsOfType("LIBRARY_ENTRY_ADDED") == before + 1);

        // Bytes no deserializables: ErrorHandlingDeserializer -> DLT sin reintentos.
        raw().send("gobook.reading.events", "user-2", "{oops").get();
        ConsumerRecord<String, String> malformed = dltRecord("gobook.reading.events.dlt");
        assertThat(malformed.headers().lastHeader(KafkaHeaders.DLT_ORIGINAL_TOPIC)).isNotNull();

        // Contrato inválido (rating fuera de rango): validación -> DLT.
        raw().send("gobook.review.events", "review-1", "{\"eventId\":\"" + UUID.randomUUID()
                + "\",\"type\":\"REVIEW_CREATED\",\"reviewId\":\"" + UUID.randomUUID() + "\",\"userId\":\""
                + UUID.randomUUID() + "\",\"bookId\":\"" + UUID.randomUUID()
                + "\",\"rating\":9,\"occurredAt\":\"" + Instant.now() + "\"}").get();
        ConsumerRecord<String, String> invalid = dltRecord("gobook.review.events.dlt");
        assertThat(new String(invalid.headers().lastHeader(KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN).value()))
                .contains("InvalidEventException");
        assertThat(analytics.eventsOfType("REVIEW_CREATED")).isZero();
    }
}
