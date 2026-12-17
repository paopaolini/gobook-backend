package cl.gobook.gobook_analytics_service.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Evento de gobook.reading.events (contrato publicado por Reading Service), validado al consumir. */
public record ReadingEvent(
        @NotNull UUID eventId,
        @NotNull @Pattern(regexp = "LIBRARY_ENTRY_ADDED|READING_STATUS_CHANGED") String type,
        @NotNull UUID entryId,
        @NotNull UUID userId,
        @NotNull UUID bookId,
        @NotNull @Pattern(regexp = "WANT_TO_READ|READING|COMPLETED|PAUSED|ABANDONED") String status,
        @NotNull Instant occurredAt) {
}
