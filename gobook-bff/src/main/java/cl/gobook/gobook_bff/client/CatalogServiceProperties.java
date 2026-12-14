package cl.gobook.gobook_bff.client;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Destino interno autorizado de Catalog Service (prefijo gobook.services.catalog).
 *
 * El BFF solo reenvía el Access Token a esta URL configurada; nunca a
 * destinos proporcionados por el usuario.
 *
 * @param baseUrl        URL base absoluta http(s), sin ruta
 * @param connectTimeout timeout de conexión
 * @param readTimeout    timeout de lectura; mayor que el presupuesto total de
 *                       Catalog hacia Open Library (8 s)
 */
@ConfigurationProperties(prefix = "gobook.services.catalog")
public record CatalogServiceProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {

    public CatalogServiceProperties {
        URI uri = URI.create(baseUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null
                || uri.getUserInfo() != null || (uri.getPath() != null && !uri.getPath().isEmpty() && !"/".equals(uri.getPath()))
                || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("gobook.services.catalog.base-url must be an absolute http(s) origin");
        }
    }

    public URI baseUri() {
        URI uri = URI.create(baseUrl);
        return URI.create(uri.getScheme() + "://" + uri.getAuthority());
    }
}
