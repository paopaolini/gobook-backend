package cl.gobook.gobook_bff.catalog;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_bff.catalog.CatalogController.ResolveBookRequest;
import cl.gobook.gobook_bff.client.CatalogClient;
import jakarta.validation.Valid;

/**
 * Administración del catálogo (API-017 a API-020). Requiere ROLE_ADMIN en el
 * BFF (SecurityConfig) y Catalog Service vuelve a exigirlo.
 */
@RestController
public class AdminController {

    public record UpdateBookRequest(
            String title, String synopsis, Integer originalPublicationYear, List<UUID> genreIds, String status) {
    }

    public record GenreRequest(String name, String description, String status) {
    }

    private final CatalogClient catalogClient;

    public AdminController(CatalogClient catalogClient) {
        this.catalogClient = catalogClient;
    }

    @PostMapping("/api/v1/admin/books/import")
    public ResponseEntity<byte[]> importBook(@Valid @RequestBody ResolveBookRequest request, @AuthenticationPrincipal Jwt jwt) {
        return catalogClient.send(HttpMethod.POST, "/api/v1/admin/books/import", Map.of(), request, jwt.getTokenValue());
    }

    @PatchMapping("/api/v1/admin/books/{id}")
    public ResponseEntity<byte[]> updateBook(
            @PathVariable UUID id, @RequestBody UpdateBookRequest request, @AuthenticationPrincipal Jwt jwt) {
        return catalogClient.send(HttpMethod.PATCH, "/api/v1/admin/books/{id}", Map.of("id", id), request,
                jwt.getTokenValue());
    }

    @PostMapping("/api/v1/admin/genres")
    public ResponseEntity<byte[]> createGenre(@RequestBody GenreRequest request, @AuthenticationPrincipal Jwt jwt) {
        return catalogClient.send(HttpMethod.POST, "/api/v1/admin/genres", Map.of(), request, jwt.getTokenValue());
    }

    @PatchMapping("/api/v1/admin/genres/{id}")
    public ResponseEntity<byte[]> updateGenre(
            @PathVariable UUID id, @RequestBody GenreRequest request, @AuthenticationPrincipal Jwt jwt) {
        return catalogClient.send(HttpMethod.PATCH, "/api/v1/admin/genres/{id}", Map.of("id", id), request,
                jwt.getTokenValue());
    }
}
