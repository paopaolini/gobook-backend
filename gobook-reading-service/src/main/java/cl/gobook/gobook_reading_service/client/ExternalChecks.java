package cl.gobook.gobook_reading_service.client;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_reading_service.service.ApiException;

/**
 * Verificaciones contra otros servicios con el token del usuario:
 * - Identidad interna y estado vigente en User Service (sin caché, EP1).
 * - Existencia de libros ACTIVE en Catalog Service.
 */
@Component
public class ExternalChecks {

    private record Identity(UUID userId, String status) {
    }

    private final InternalServiceClient userClient;
    private final InternalServiceClient catalogClient;

    /** Constructor de producción (Spring); el segundo constructor se usa en pruebas con dobles. */
    @Autowired
    public ExternalChecks(
            @Value("${gobook.services.user.base-url}") String userUrl,
            @Value("${gobook.services.catalog.base-url}") String catalogUrl,
            @Value("${gobook.services.connect-timeout:2s}") Duration connectTimeout,
            @Value("${gobook.services.read-timeout:5s}") Duration readTimeout) {
        this(InternalServiceClient.create(userUrl, connectTimeout, readTimeout),
                InternalServiceClient.create(catalogUrl, connectTimeout, readTimeout));
    }

    public ExternalChecks(InternalServiceClient userClient, InternalServiceClient catalogClient) {
        this.userClient = userClient;
        this.catalogClient = catalogClient;
    }

    /** UUID interno del usuario del token; User Service lo deriva de iss + sub. */
    public UUID currentUserId(String accessToken) {
        try {
            Identity identity = userClient.get("/api/v1/internal/identity", Map.of(),
                    new ParameterizedTypeReference<Identity>() { }, accessToken);
            if (identity == null || identity.userId() == null) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                        "The identity service returned no user.");
            }
            return identity.userId();
        } catch (InternalServiceClient.DependencyStatusException e) {
            if (e.status() == 403) {
                throw new ApiException(HttpStatus.FORBIDDEN, "USER_NOT_ACTIVE", "The user is not active.");
            }
            if (e.status() == 401) {
                throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "The token was rejected.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                    "The identity service is unavailable.");
        }
    }

    /** Verifica que el libro exista y esté disponible (Catalog responde 404 si no o si está INACTIVE). */
    public void requireBook(UUID bookId, String accessToken) {
        try {
            catalogClient.get("/api/v1/books/{id}", Map.of("id", bookId),
                    new ParameterizedTypeReference<Map<String, Object>>() { }, accessToken);
        } catch (InternalServiceClient.DependencyStatusException e) {
            if (e.status() == 404 || e.status() == 400) {
                throw new ApiException(HttpStatus.NOT_FOUND, "BOOK_NOT_FOUND", "Book not found.");
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                    "The catalog service is unavailable.");
        }
    }
}
