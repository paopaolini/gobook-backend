package cl.gobook.gobook_bff.catalog;

import java.util.Map;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_bff.client.CatalogClient;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Exposición pública de API-005 a API-009 a través del BFF.
 *
 * Solo se reenvían parámetros conocidos (lista blanca). Catalog Service
 * aplica las validaciones de negocio y vuelve a validar el JWT.
 * La autorización (scope + rol READER o ADMIN) se define en SecurityConfig.
 */
@RestController
public class CatalogController {

    private final CatalogClient catalogClient;
    private final ResponseAggregator aggregator;

    public CatalogController(CatalogClient catalogClient, ResponseAggregator aggregator) {
        this.catalogClient = catalogClient;
        this.aggregator = aggregator;
    }

    /** API-009: cuerpo validado antes de reenviarlo. */
    public record ResolveBookRequest(
            @NotBlank @Size(max = 20) String provider,
            @NotBlank @Size(max = 255) String externalId) {
    }

    @GetMapping("/api/v1/books")
    public ResponseEntity<byte[]> listBooks(
            @RequestParam(required = false) UUID genreId,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @AuthenticationPrincipal Jwt jwt) {
        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        add(query, "genreId", genreId);
        add(query, "page", page);
        add(query, "size", size);
        add(query, "sort", sort);
        return catalogClient.get("/api/v1/books", Map.of(), query, jwt.getTokenValue());
    }

    @GetMapping("/api/v1/books/search")
    public ResponseEntity<byte[]> search(
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String author,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @AuthenticationPrincipal Jwt jwt) {
        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        add(query, "title", title);
        add(query, "author", author);
        add(query, "page", page);
        add(query, "size", size);
        return catalogClient.get("/api/v1/books/search", Map.of(), query, jwt.getTokenValue());
    }

    /** API-006 enriquecido con la valoración real de Reading Service. */
    @GetMapping("/api/v1/books/{id}")
    public ResponseEntity<byte[]> getBook(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        ResponseEntity<byte[]> book = catalogClient.get("/api/v1/books/{id}", Map.of("id", id), null, jwt.getTokenValue());
        return aggregator.withRating(book, id, jwt.getTokenValue());
    }

    @GetMapping("/api/v1/genres")
    public ResponseEntity<byte[]> listGenres(@AuthenticationPrincipal Jwt jwt) {
        return catalogClient.get("/api/v1/genres", Map.of(), null, jwt.getTokenValue());
    }

    @PostMapping("/api/v1/books/resolve")
    public ResponseEntity<byte[]> resolve(@Valid @RequestBody ResolveBookRequest request, @AuthenticationPrincipal Jwt jwt) {
        return catalogClient.post("/api/v1/books/resolve", request, jwt.getTokenValue());
    }

    private static void add(MultiValueMap<String, String> query, String name, Object value) {
        if (value != null && !value.toString().isBlank()) {
            query.add(name, value.toString());
        }
    }
}
