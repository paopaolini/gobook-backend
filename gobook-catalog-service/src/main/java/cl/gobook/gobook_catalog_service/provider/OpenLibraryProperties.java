package cl.gobook.gobook_catalog_service.provider;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración de la integración con Open Library (prefijo gobook.open-library).
 *
 * @param baseUrl          URL fija del proveedor; nunca proviene del usuario
 * @param coversBaseUrl    URL fija del servicio de portadas
 * @param contact          contacto opcional para el User-Agent (correo o URL)
 * @param connectTimeout   timeout de conexión por solicitud
 * @param readTimeout      timeout de lectura por solicitud
 * @param operationBudget  tiempo máximo total de una búsqueda o resolución
 * @param maxAuthors       máximo de autores consultados por obra
 * @param cacheMaxEntries  tamaño máximo de cada caché en memoria
 * @param cacheTtl         vigencia de las entradas de caché
 */
@ConfigurationProperties(prefix = "gobook.open-library")
public record OpenLibraryProperties(
        String baseUrl,
        String coversBaseUrl,
        String contact,
        Duration connectTimeout,
        Duration readTimeout,
        Duration operationBudget,
        int maxAuthors,
        int cacheMaxEntries,
        Duration cacheTtl) {

    /** Solicitudes por segundo permitidas por Open Library según la identificación. */
    public int permitsPerSecond() {
        return hasValidContact() ? 3 : 1;
    }

    /** Contacto válido: un correo o una URL http(s), sin espacios. */
    public boolean hasValidContact() {
        if (contact == null || contact.isBlank() || contact.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        return contact.matches("^[^@]+@[^@]+\\.[^@]+$") || contact.matches("^https?://\\S+$");
    }

    /** User-Agent identificable exigido por Open Library. */
    public String userAgent() {
        return hasValidContact()
                ? "goBook/0.1 (academic project; " + contact + ")"
                : "goBook/0.1 (academic project)";
    }
}
