package cl.gobook.gobook_reading_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.domain.Page;

/** Contratos de API-010 a API-016 y de la valoración interna. */
public final class ReadingDtos {

    private ReadingDtos() {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

        public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
            return new PageResponse<>(page.getContent().stream().map(mapper).toList(),
                    page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
        }
    }

    /** API-011. editionId solo admite null durante la EP1 (D6). */
    public record CreateLibraryEntryRequest(UUID bookId, UUID editionId, String status) {
    }

    /** API-012. */
    public record UpdateReadingStatusRequest(String status) {
    }

    public record LibraryEntryResponse(
            UUID id,
            UUID bookId,
            UUID editionId,
            String status,
            Instant addedAt,
            Instant updatedAt,
            Instant completedAt) {
    }

    /** API-014. */
    public record CreateReviewRequest(String content, Integer rating) {
    }

    /** API-015: campos null u omitidos no cambian. */
    public record UpdateReviewRequest(String content, Integer rating) {
    }

    /**
     * API-013. userId es interno: el BFF lo reemplaza por el username y no lo
     * entrega a Angular. mine indica si pertenece al usuario autenticado.
     */
    public record ReviewResponse(
            UUID id,
            UUID bookId,
            UUID userId,
            String content,
            int rating,
            boolean mine,
            Instant createdAt,
            Instant updatedAt) {
    }

    /** Interno: valoración calculada solo con reseñas de goBook. */
    public record RatingSummaryResponse(UUID bookId, Double averageRating, long reviewCount) {
    }
}
