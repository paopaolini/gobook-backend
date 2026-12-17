package cl.gobook.gobook_reading_service.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import cl.gobook.gobook_reading_service.entity.ReadingReport;

/** DTO REST de los informes de lectura asíncronos (EP3). */
public final class ReportDtos {

    private ReportDtos() {
    }

    public record ReportResponse(
            UUID id,
            String status,
            Instant requestedAt,
            Instant completedAt,
            Integer totalBooks,
            Integer wantToReadBooks,
            Integer readingBooks,
            Integer completedBooks,
            Integer reviewsCount,
            BigDecimal averageRating,
            String failureReason) {

        public static ReportResponse from(ReadingReport r) {
            return new ReportResponse(r.getId(), r.getStatus().name(), r.getRequestedAt(), r.getCompletedAt(),
                    r.getTotalBooks(), r.getWantToReadBooks(), r.getReadingBooks(), r.getCompletedBooks(),
                    r.getReviewsCount(), r.getAverageRating(), r.getFailureReason());
        }
    }

    /** Datos mínimos para publicar una solicitud ya confirmada en la base de datos. */
    public record ReportTicket(UUID reportId, UUID eventId) {
    }

    /** Resultado de procesar un informe (sin datos de negocio más allá de lo necesario). */
    public record GenerationResult(Outcome outcome, UUID reportId, UUID userId) {

        public enum Outcome {
            COMPLETED,
            ALREADY_PROCESSED,
            NOT_FOUND
        }
    }
}
