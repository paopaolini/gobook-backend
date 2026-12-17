package cl.gobook.gobook_analytics_service.listener;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_analytics_service.dto.ReadingEvent;
import cl.gobook.gobook_analytics_service.dto.ReviewEvent;
import cl.gobook.gobook_analytics_service.service.AnalyticsService;

/**
 * Consumidores Kafka (EP5). Cada tópico tiene su propio grupo de consumidores
 * independiente (offsets propios), con concurrencia igual al número de particiones.
 * El commit de offset ocurre por registro tras procesarlo (ack-mode=record);
 * los errores los gestiona DefaultErrorHandler (reintentos y DLT).
 */
@Component
public class AnalyticsListeners {

    private static final Logger log = LoggerFactory.getLogger(AnalyticsListeners.class);

    private final AnalyticsService analytics;

    public AnalyticsListeners(AnalyticsService analytics) {
        this.analytics = analytics;
    }

    @KafkaListener(id = "analyticsReadingListener",
            topics = "${gobook.analytics.topics.reading-events}",
            groupId = "${gobook.analytics.groups.reading}",
            concurrency = "${gobook.analytics.listener-concurrency}",
            properties = "spring.json.value.default.type=cl.gobook.gobook_analytics_service.dto.ReadingEvent")
    public void onReadingEvent(ConsumerRecord<String, ReadingEvent> record) {
        AnalyticsService.Result result = analytics.recordReading(record.value());
        log.info("Evento de lectura consumido: partition={} offset={} type={} eventId={} resultado={}",
                record.partition(), record.offset(), record.value().type(), record.value().eventId(), result);
    }

    @KafkaListener(id = "analyticsReviewListener",
            topics = "${gobook.analytics.topics.review-events}",
            groupId = "${gobook.analytics.groups.reviews}",
            concurrency = "${gobook.analytics.listener-concurrency}",
            properties = "spring.json.value.default.type=cl.gobook.gobook_analytics_service.dto.ReviewEvent")
    public void onReviewEvent(ConsumerRecord<String, ReviewEvent> record) {
        AnalyticsService.Result result = analytics.recordReview(record.value());
        log.info("Evento de reseña consumido: partition={} offset={} type={} eventId={} resultado={}",
                record.partition(), record.offset(), record.value().type(), record.value().eventId(), result);
    }

    /** Auditoría de los DLT: registra el origen y la clase de la excepción, nunca el contenido. */
    @KafkaListener(id = "analyticsDeadLetterAudit",
            topics = {"${gobook.analytics.topics.reading-events}${gobook.analytics.dead-letter-suffix}",
                    "${gobook.analytics.topics.review-events}${gobook.analytics.dead-letter-suffix}"},
            groupId = "${gobook.analytics.groups.dead-letter}",
            properties = "value.deserializer=org.apache.kafka.common.serialization.ByteArrayDeserializer")
    public void onDeadLetter(ConsumerRecord<String, byte[]> record) {
        log.error("DLT: topic={} partition={} offset={} origen={} offsetOrigen={} excepción={}",
                record.topic(), record.partition(), record.offset(),
                header(record, KafkaHeaders.DLT_ORIGINAL_TOPIC), headerLong(record, KafkaHeaders.DLT_ORIGINAL_OFFSET),
                header(record, KafkaHeaders.DLT_EXCEPTION_FQCN));
    }

    private static String header(ConsumerRecord<?, ?> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }

    private static Long headerLong(ConsumerRecord<?, ?> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null || header.value().length != Long.BYTES ? null
                : java.nio.ByteBuffer.wrap(header.value()).getLong();
    }
}
