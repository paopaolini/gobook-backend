package cl.gobook.gobook_bff.catalog;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_bff.client.ReadingClient;
import cl.gobook.gobook_bff.client.UserClient;

/**
 * Exposición de API-001 a API-004 (User) y API-010 a API-016 (Reading).
 *
 * Los cuerpos se reciben como DTOs cerrados (lista blanca de campos) y nunca
 * contienen userId: la identidad la resuelven los servicios desde el JWT.
 * La autorización (scope + READER o ADMIN) se define en SecurityConfig.
 */
@RestController
public class ReaderController {

    public record ProfileRequest(String username, String biography) {
    }

    public record GenresRequest(List<UUID> genreIds) {
    }

    public record LibraryEntryRequest(UUID bookId, UUID editionId, String status) {
    }

    public record StatusRequest(String status) {
    }

    public record ReviewRequest(String content, Integer rating) {
    }

    private final UserClient userClient;
    private final ReadingClient readingClient;
    private final ResponseAggregator aggregator;

    public ReaderController(UserClient userClient, ReadingClient readingClient, ResponseAggregator aggregator) {
        this.userClient = userClient;
        this.readingClient = readingClient;
        this.aggregator = aggregator;
    }

    // ---------- User Service ----------

    @PostMapping("/api/v1/me/profile")
    public ResponseEntity<byte[]> createProfile(@RequestBody ProfileRequest request, @AuthenticationPrincipal Jwt jwt) {
        return userClient.send(HttpMethod.POST, "/api/v1/me/profile", Map.of(), request, jwt.getTokenValue());
    }

    @GetMapping("/api/v1/me/profile")
    public ResponseEntity<byte[]> getProfile(@AuthenticationPrincipal Jwt jwt) {
        return userClient.get("/api/v1/me/profile", Map.of(), null, jwt.getTokenValue());
    }

    @PatchMapping("/api/v1/me/profile")
    public ResponseEntity<byte[]> updateProfile(@RequestBody ProfileRequest request, @AuthenticationPrincipal Jwt jwt) {
        return userClient.send(HttpMethod.PATCH, "/api/v1/me/profile", Map.of(), request, jwt.getTokenValue());
    }

    @PutMapping("/api/v1/me/genres")
    public ResponseEntity<byte[]> replaceGenres(@RequestBody GenresRequest request, @AuthenticationPrincipal Jwt jwt) {
        return userClient.send(HttpMethod.PUT, "/api/v1/me/genres", Map.of(), request, jwt.getTokenValue());
    }

    // ---------- Reading Service: biblioteca ----------

    @GetMapping("/api/v1/me/library")
    public ResponseEntity<byte[]> library(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @AuthenticationPrincipal Jwt jwt) {
        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        add(query, "status", status);
        add(query, "page", page);
        add(query, "size", size);
        add(query, "sort", sort);
        return readingClient.get("/api/v1/me/library", Map.of(), query, jwt.getTokenValue());
    }

    @PostMapping("/api/v1/me/library")
    public ResponseEntity<byte[]> addToLibrary(@RequestBody LibraryEntryRequest request, @AuthenticationPrincipal Jwt jwt) {
        return readingClient.send(HttpMethod.POST, "/api/v1/me/library", Map.of(), request, jwt.getTokenValue());
    }

    @PatchMapping("/api/v1/me/library/{id}")
    public ResponseEntity<byte[]> updateLibraryEntry(
            @PathVariable UUID id, @RequestBody StatusRequest request, @AuthenticationPrincipal Jwt jwt) {
        return readingClient.send(HttpMethod.PATCH, "/api/v1/me/library/{id}", Map.of("id", id), request,
                jwt.getTokenValue());
    }

    // ---------- Reading Service: reseñas ----------

    @GetMapping("/api/v1/books/{id}/reviews")
    public ResponseEntity<byte[]> reviews(
            @PathVariable UUID id,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String sort,
            @AuthenticationPrincipal Jwt jwt) {
        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        add(query, "page", page);
        add(query, "size", size);
        add(query, "sort", sort);
        ResponseEntity<byte[]> reviews = readingClient.get("/api/v1/books/{id}/reviews", Map.of("id", id), query,
                jwt.getTokenValue());
        return aggregator.withUsernames(reviews, jwt.getTokenValue());
    }

    @PostMapping("/api/v1/books/{id}/reviews")
    public ResponseEntity<byte[]> createReview(
            @PathVariable UUID id, @RequestBody ReviewRequest request, @AuthenticationPrincipal Jwt jwt) {
        return readingClient.send(HttpMethod.POST, "/api/v1/books/{id}/reviews", Map.of("id", id), request,
                jwt.getTokenValue());
    }

    @PatchMapping("/api/v1/reviews/{id}")
    public ResponseEntity<byte[]> updateReview(
            @PathVariable UUID id, @RequestBody ReviewRequest request, @AuthenticationPrincipal Jwt jwt) {
        return readingClient.send(HttpMethod.PATCH, "/api/v1/reviews/{id}", Map.of("id", id), request,
                jwt.getTokenValue());
    }

    @DeleteMapping("/api/v1/reviews/{id}")
    public ResponseEntity<byte[]> deleteReview(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        return readingClient.send(HttpMethod.DELETE, "/api/v1/reviews/{id}", Map.of("id", id), null,
                jwt.getTokenValue());
    }

    private static void add(MultiValueMap<String, String> query, String name, Object value) {
        if (value != null && !value.toString().isBlank()) {
            query.add(name, value.toString());
        }
    }
}
