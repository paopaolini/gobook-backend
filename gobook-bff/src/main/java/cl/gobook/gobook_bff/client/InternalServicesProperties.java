package cl.gobook.gobook_bff.client;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Destinos internos autorizados de User y Reading Service (prefijo gobook.services).
 * Cada origen se valida con las mismas reglas que Catalog (http(s), sin ruta,
 * credenciales ni query); el BFF solo reenvía el token a estos orígenes.
 */
@ConfigurationProperties(prefix = "gobook.services")
public record InternalServicesProperties(Endpoint user, Endpoint reading) {

    public record Endpoint(String baseUrl, Duration connectTimeout, Duration readTimeout) {

        public Endpoint {
            // Reutiliza la validación de origen del Sprint 5.
            new CatalogServiceProperties(baseUrl, connectTimeout, readTimeout);
        }

        CatalogServiceProperties asOrigin() {
            return new CatalogServiceProperties(baseUrl, connectTimeout, readTimeout);
        }
    }
}
