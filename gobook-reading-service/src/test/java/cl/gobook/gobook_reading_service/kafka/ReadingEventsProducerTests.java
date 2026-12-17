package cl.gobook.gobook_reading_service.kafka;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.LibraryChange;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.LibraryEntryChanged;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.ReviewChange;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.ReviewChanged;
import cl.gobook.gobook_reading_service.repository.LibraryEntryRepository;
import cl.gobook.gobook_reading_service.repository.ReviewRepository;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateReviewRequest;
import cl.gobook.gobook_reading_service.service.ReadingService;

/**
 * Productor Kafka con broker embebido (un nodo, en memoria): serialización JSON
 * sin cabeceras de tipo, claves de partición y tópicos centralizados.
 * La verificación contra el clúster real de 3 brokers es funcional (Docker Compose).
 */
@EmbeddedKafka(partitions = 3, topics = {"gobook.reading.events", "gobook.review.events"})
class ReadingEventsProducerTests {

    private static final KafkaTopicsProperties TOPICS = new KafkaTopicsProperties(
            new KafkaTopicsProperties.Topic("gobook.reading.events", 3, (short) 1, 1, 604800000L, "delete"),
            new KafkaTopicsProperties.Topic("gobook.review.events", 3, (short) 1, 1, 2592000000L, "compact,delete"));

    private static ReadingEventsProducer producer(EmbeddedKafkaBroker broker) {
        Map<String, Object> props = KafkaTestUtils.producerProps(broker.getBrokersAsString());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JacksonJsonSerializer.class);
        props.put("spring.json.add.type.headers", false);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        return new ReadingEventsProducer(new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props)), TOPICS);
    }

    private static Consumer<String, String> consumer(EmbeddedKafkaBroker broker, String topic) {
        Map<String, Object> props = KafkaTestUtils.consumerProps(broker, "test-" + UUID.randomUUID(), false);
        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props, new StringDeserializer(),
                new StringDeserializer()).createConsumer();
        broker.consumeFromAnEmbeddedTopic(consumer, topic);
        return consumer;
    }

    @Test
    void libraryChangeIsPublishedKeyedByUserWithoutTypeHeaders(EmbeddedKafkaBroker broker) throws Exception {
        UUID userId = UUID.randomUUID();
        producer(broker).onLibraryChange(new LibraryEntryChanged(LibraryChange.READING_STATUS_CHANGED,
                UUID.randomUUID(), userId, UUID.randomUUID(), "COMPLETED", Instant.now()));

        try (Consumer<String, String> consumer = consumer(broker, "gobook.reading.events")) {
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, "gobook.reading.events",
                    Duration.ofSeconds(10));
            assertThat(record.key()).isEqualTo(userId.toString());
            assertThat(record.value()).contains("\"type\":\"READING_STATUS_CHANGED\"").contains("\"eventId\"")
                    .contains("\"status\":\"COMPLETED\"");
            assertThat(record.headers().lastHeader("__TypeId__")).isNull();
        }
    }

    @Test
    void reviewChangeIsPublishedKeyedByReviewWithoutContent(EmbeddedKafkaBroker broker) throws Exception {
        UUID reviewId = UUID.randomUUID();
        producer(broker).onReviewChange(new ReviewChanged(ReviewChange.REVIEW_CREATED, reviewId, UUID.randomUUID(),
                UUID.randomUUID(), (short) 4, Instant.now()));

        try (Consumer<String, String> consumer = consumer(broker, "gobook.review.events")) {
            ConsumerRecord<String, String> record = KafkaTestUtils.getSingleRecord(consumer, "gobook.review.events",
                    Duration.ofSeconds(10));
            assertThat(record.key()).isEqualTo(reviewId.toString());
            assertThat(record.value()).contains("\"type\":\"REVIEW_CREATED\"").contains("\"rating\":4")
                    .doesNotContain("content");
        }
    }

    @Test
    void topicDefinitionsComeFromCentralizedConfiguration() {
        var topic = KafkaTopicsConfig.topic(TOPICS.reviewEvents());
        assertThat(topic.name()).isEqualTo("gobook.review.events");
        assertThat(topic.numPartitions()).isEqualTo(3);
        assertThat(topic.configs()).containsEntry("cleanup.policy", "compact,delete")
                .containsEntry("retention.ms", "2592000000").containsEntry("min.insync.replicas", "1");
    }

    @Test
    void readingServicePublishesDomainEventOnReviewCreation() {
        LibraryEntryRepository library = mock(LibraryEntryRepository.class);
        ReviewRepository reviews = mock(ReviewRepository.class);
        ApplicationEventPublisher publisher = mock(ApplicationEventPublisher.class);
        when(reviews.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        ReadingService service = new ReadingService(library, reviews, publisher);

        service.createReview(UUID.randomUUID(), UUID.randomUUID(), new CreateReviewRequest("Muy bueno", 5));

        ArgumentCaptor<Object> event = ArgumentCaptor.forClass(Object.class);
        verify(publisher).publishEvent(event.capture());
        assertThat(event.getValue()).isInstanceOfSatisfying(ReviewChanged.class,
                e -> assertThat(e.type()).isEqualTo(ReviewChange.REVIEW_CREATED));
    }
}
