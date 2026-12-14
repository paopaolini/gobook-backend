package cl.gobook.gobook_bff.catalog;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

import cl.gobook.gobook_bff.client.ReadingClient;
import cl.gobook.gobook_bff.client.UserClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Composición de respuestas en el BFF (API-006 y API-013).
 *
 * - Detalle de libro: agrega averageRating, reviewCount y ratingAvailable.
 *   ratingAvailable=false indica fallo de Reading Service; un libro sin
 *   reseñas tiene ratingAvailable=true, reviewCount=0 y averageRating=null.
 * - Reseñas: reemplaza el userId interno por el username con una sola
 *   consulta por lote a User Service; nunca expone userId, sub ni correos.
 */
@Component
public class ResponseAggregator {

    private final ReadingClient readingClient;
    private final UserClient userClient;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    public ResponseAggregator(ReadingClient readingClient, UserClient userClient) {
        this.readingClient = readingClient;
        this.userClient = userClient;
    }

    public ResponseEntity<byte[]> withRating(ResponseEntity<byte[]> book, Object bookId, String token) {
        if (!book.getStatusCode().is2xxSuccessful() || book.getBody() == null) {
            return book;
        }
        ObjectNode node = (ObjectNode) jsonMapper.readTree(book.getBody());
        JsonNode rating = fetch(() -> readingClient.get("/api/v1/internal/books/{id}/rating",
                Map.of("id", bookId), null, token));
        if (rating != null && rating.has("reviewCount")) {
            node.set("averageRating", rating.get("averageRating"));
            node.put("reviewCount", rating.get("reviewCount").asLong());
            node.put("ratingAvailable", true);
        } else {
            node.putNull("averageRating");
            node.putNull("reviewCount");
            node.put("ratingAvailable", false);
        }
        return json(book, node);
    }

    public ResponseEntity<byte[]> withUsernames(ResponseEntity<byte[]> reviews, String token) {
        if (!reviews.getStatusCode().is2xxSuccessful() || reviews.getBody() == null) {
            return reviews;
        }
        ObjectNode page = (ObjectNode) jsonMapper.readTree(reviews.getBody());
        ArrayNode content = page.withArray("content");
        Set<String> userIds = new LinkedHashSet<>();
        content.forEach(review -> userIds.add(review.path("userId").asString()));

        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        userIds.forEach(id -> query.add("ids", id));
        JsonNode users = userIds.isEmpty() ? null
                : fetch(() -> userClient.get("/api/v1/internal/usernames", Map.of(), query, token));
        Map<String, String> names = new java.util.HashMap<>();
        if (users != null && users.isArray()) {
            users.forEach(u -> names.put(u.path("userId").asString(), u.path("username").asString()));
        }
        content.forEach(review -> {
            ObjectNode r = (ObjectNode) review;
            String name = names.get(r.path("userId").asString());
            if (name == null) {
                r.putNull("username");
            } else {
                r.put("username", name);
            }
            r.remove("userId");
        });
        return json(reviews, page);
    }

    /** Llamada opcional: cualquier fallo devuelve null (degradación controlada). */
    private JsonNode fetch(java.util.function.Supplier<ResponseEntity<byte[]>> call) {
        try {
            ResponseEntity<byte[]> response = call.get();
            if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
                return null;
            }
            return jsonMapper.readTree(response.getBody());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private ResponseEntity<byte[]> json(ResponseEntity<byte[]> original, JsonNode node) {
        return ResponseEntity.status(original.getStatusCode())
                .contentType(MediaType.APPLICATION_JSON)
                .body(jsonMapper.writeValueAsString(node).getBytes(StandardCharsets.UTF_8));
    }
}
