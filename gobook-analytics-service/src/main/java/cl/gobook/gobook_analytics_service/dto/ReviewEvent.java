package cl.gobook.gobook_analytics_service.dto;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** Evento de gobook.review.events (contrato publicado por Reading Service), validado al consumir. */
public record ReviewEvent(
        @NotNull UUID eventId,
        @NotNull @Pattern(regexp = "REVIEW_CREATED|REVIEW_UPDATED|REVIEW_DELETED") String type,
        @NotNull UUID reviewId,
        @NotNull UUID userId,
        @NotNull UUID bookId,
        @NotNull @Min(1) @Max(5) Integer rating,
        @NotNull Instant occurredAt) {
}
