package cl.gobook.gobook_reading_service.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Eventos de dominio internos (en memoria) publicados por ReadingService dentro
 * de la transacción. Solo se envían a Kafka después del commit y únicamente con
 * el perfil "kafka" (ver kafka.ReadingEventsProducer).
 */
public final class ReadingDomainEvents {

    private ReadingDomainEvents() {
    }

    public enum LibraryChange {
        LIBRARY_ENTRY_ADDED,
        READING_STATUS_CHANGED
    }

    public enum ReviewChange {
        REVIEW_CREATED,
        REVIEW_UPDATED,
        REVIEW_DELETED
    }

    public record LibraryEntryChanged(LibraryChange type, UUID entryId, UUID userId, UUID bookId, String status,
            Instant occurredAt) {
    }

    public record ReviewChanged(ReviewChange type, UUID reviewId, UUID userId, UUID bookId, Short rating,
            Instant occurredAt) {
    }
}
