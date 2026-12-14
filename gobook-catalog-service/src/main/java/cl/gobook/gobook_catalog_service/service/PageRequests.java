package cl.gobook.gobook_catalog_service.service;

import java.util.Map;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

/**
 * Validación de paginación (API-CONTRACTS §9): page >= 0, 1 <= size <= 100,
 * y ordenamiento solo por propiedades permitidas.
 */
public final class PageRequests {

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;
    public static final int MAX_EXTERNAL_SIZE = 20;

    private static final Map<String, String> SORTABLE = Map.of("title", "title", "createdAt", "createdAt");

    private PageRequests() {
    }

    public static void validate(int page, int size, int maxSize) {
        if (page < 0) {
            throw new InvalidRequestException("page must be greater than or equal to 0.");
        }
        if (size < 1 || size > maxSize) {
            throw new InvalidRequestException("size must be between 1 and " + maxSize + ".");
        }
    }

    /** sort con formato "propiedad" o "propiedad,asc|desc"; por defecto title ascendente. */
    public static PageRequest of(int page, int size, String sort) {
        validate(page, size, MAX_SIZE);
        if (sort == null || sort.isBlank()) {
            return PageRequest.of(page, size, Sort.by("title").ascending());
        }
        String[] parts = sort.split(",", -1);
        String property = SORTABLE.get(parts[0].strip());
        if (property == null || parts.length > 2) {
            throw new InvalidRequestException("sort must be title or createdAt, optionally followed by ,asc or ,desc.");
        }
        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            direction = switch (parts[1].strip().toLowerCase()) {
                case "asc" -> Sort.Direction.ASC;
                case "desc" -> Sort.Direction.DESC;
                default -> throw new InvalidRequestException("sort direction must be asc or desc.");
            };
        }
        return PageRequest.of(page, size, Sort.by(direction, property));
    }
}
