package cl.gobook.gobook_reading_service.kafka;

import java.time.Instant;
import java.util.UUID;

/**
 * Contratos JSON publicados en Kafka (DTO sin tipos polimórficos ni cabeceras de tipo).
 * Solo identificadores y datos mínimos: sin JWT, contenido de reseñas ni datos personales.
 */
public final class KafkaEventMessages {

    private KafkaEventMessages() {
    }

    /** gobook.reading.events (clave = userId: orden por usuario dentro de la partición). */
    public record ReadingEvent(UUID eventId, String type, UUID entryId, UUID userId, UUID bookId, String status,
            Instant occurredAt) {
    }

    /** gobook.review.events (clave = reviewId: compactación conserva el último estado por reseña). */
    public record ReviewEvent(UUID eventId, String type, UUID reviewId, UUID userId, UUID bookId, Integer rating,
            Instant occurredAt) {
    }
}
