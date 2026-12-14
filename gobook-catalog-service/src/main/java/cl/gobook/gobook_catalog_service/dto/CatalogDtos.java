package cl.gobook.gobook_catalog_service.dto;

import java.util.List;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.data.domain.Page;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Contratos públicos de Catalog Service (API-005 a API-009).
 * Las entidades JPA nunca se exponen directamente.
 */
public final class CatalogDtos {

    private CatalogDtos() {
    }

    /** Formato de paginación de API-CONTRACTS §9. */
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

        public static <E, T> PageResponse<T> from(Page<E> page, Function<E, T> mapper) {
            return new PageResponse<>(
                    page.getContent().stream().map(mapper).toList(),
                    page.getNumber(),
                    page.getSize(),
                    page.getTotalElements(),
                    page.getTotalPages());
        }
    }

    public record AuthorResponse(UUID id, String name) {
    }

    public record GenreResponse(UUID id, String name, String description) {
    }

    public record EditionResponse(
            UUID id,
            String isbn,
            String publisher,
            String language,
            Integer pageCount,
            String coverUrl,
            String publicationDateText) {
    }

    /** API-005 y resultados locales de API-007. */
    public record BookResponse(
            UUID id,
            String title,
            Integer originalPublicationYear,
            List<AuthorResponse> authors,
            List<GenreResponse> genres) {
    }

    /**
     * API-006. averageRating y reviewCount pertenecen a Reading Service:
     * mientras no exista esa integración se devuelven null y 0.
     */
    public record BookDetailResponse(
            UUID id,
            String title,
            String synopsis,
            Integer originalPublicationYear,
            List<AuthorResponse> authors,
            List<GenreResponse> genres,
            List<EditionResponse> editions,
            List<ExternalIdentifierResponse> externalIdentifiers,
            Double averageRating,
            long reviewCount) {
    }

    public record ExternalIdentifierResponse(String provider, String externalId) {
    }

    public record ExternalAuthorResponse(String name) {
    }

    /** Resultado externo de API-007. bookId es null si la obra no está importada. */
    public record BookSearchResult(
            UUID bookId,
            String provider,
            String externalId,
            String title,
            List<ExternalAuthorResponse> authors,
            Integer originalPublicationYear,
            String coverUrl,
            boolean imported) {
    }

    /** Sección externa de API-007; available=false si Open Library no respondió. */
    public record ExternalSearchSection(
            boolean available,
            List<BookSearchResult> content,
            int page,
            int size,
            long totalElements) {
    }

    /** API-007: resultados locales y externos diferenciados, con paginación independiente. */
    public record BookSearchResponse(PageResponse<BookResponse> local, ExternalSearchSection external) {
    }

    /** API-009. */
    public record ResolveBookRequest(
            @NotBlank @Size(max = 20) String provider,
            @NotBlank @Size(max = 255) String externalId) {
    }

    public record ResolveBookResponse(UUID bookId, String provider, String externalId, boolean created) {
    }
}
