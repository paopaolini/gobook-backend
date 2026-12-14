package cl.gobook.gobook_bff.security;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Orígenes autorizados para CORS (frontend Angular).
 * No se admite el comodín "*".
 */
@ConfigurationProperties(prefix = "gobook.security.cors")
public record CorsProperties(List<String> allowedOrigins) {

    public CorsProperties {
        allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);

        if (allowedOrigins.contains("*")) {
            throw new IllegalStateException(
                    "Wildcard CORS origin is not allowed: gobook.security.cors.allowed-origins");
        }
    }
}
