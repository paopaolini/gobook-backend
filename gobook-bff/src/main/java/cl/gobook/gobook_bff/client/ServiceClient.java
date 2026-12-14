package cl.gobook.gobook_bff.client;

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.http.HttpTimeoutException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * Cliente interno BFF -> microservicio (base común de Catalog, User y Reading).
 *
 * Propagación del token (decisión del Sprint 5):
 * - Reenvía el Access Token original del usuario únicamente al origen
 *   configurado en gobook.services.{servicio}.base-url.
 * - Las rutas son plantillas fijas del BFF bajo /api/v1/; las variables se
 *   codifican y el URI final se verifica contra el origen configurado.
 * - El cliente HTTP no sigue redirecciones; una respuesta 3xx se trata como
 *   inválida (502), de modo que el token nunca viaja a otro destino.
 * - El servicio destino vuelve a validar el JWT.
 *
 * Las respuestas (estado, Content-Type y cuerpo) se devuelven tal cual,
 * incluidos los errores Problem Details.
 */
public class ServiceClient {

    private static final String ALLOWED_PREFIX = "/api/v1/";

    private final RestClient restClient;
    private final URI baseUri;

    public ServiceClient(RestClient restClient, URI baseUri) {
        this.restClient = restClient;
        this.baseUri = baseUri;
    }

    public ResponseEntity<byte[]> get(String pathTemplate, Map<String, ?> uriVariables,
            MultiValueMap<String, String> query, String accessToken) {
        return exchange(HttpMethod.GET, buildUri(pathTemplate, uriVariables, query), null, accessToken);
    }

    public ResponseEntity<byte[]> post(String pathTemplate, Object body, String accessToken) {
        return exchange(HttpMethod.POST, buildUri(pathTemplate, Map.of(), null), body, accessToken);
    }

    /** Operación genérica (POST, PUT, PATCH, DELETE) con ruta fija y variables codificadas. */
    public ResponseEntity<byte[]> send(HttpMethod method, String pathTemplate, Map<String, ?> uriVariables,
            Object body, String accessToken) {
        return exchange(method, buildUri(pathTemplate, uriVariables, null), body, accessToken);
    }

    URI buildUri(String pathTemplate, Map<String, ?> uriVariables, MultiValueMap<String, String> query) {
        if (pathTemplate == null || !pathTemplate.startsWith(ALLOWED_PREFIX) || pathTemplate.contains("..")
                || pathTemplate.contains("//")) {
            throw new IllegalArgumentException("Only fixed /api/v1/ path templates are allowed");
        }
        UriComponentsBuilder builder = UriComponentsBuilder.fromUri(baseUri).path(pathTemplate);
        Map<String, Object> variables = new HashMap<>(uriVariables);
        if (query != null) {
            // Los valores se pasan como variables para codificarlos estrictamente
            // (un valor como "a&size=999" no puede inyectar parámetros).
            query.forEach((name, values) -> {
                for (int i = 0; i < values.size(); i++) {
                    String variable = "q_" + name + "_" + i;
                    builder.queryParam(name, "{" + variable + "}");
                    variables.put(variable, values.get(i));
                }
            });
        }
        URI uri = builder.encode().buildAndExpand(variables).toUri();
        if (!Objects.equals(uri.getScheme(), baseUri.getScheme())
                || !Objects.equals(uri.getRawAuthority(), baseUri.getRawAuthority())) {
            throw new IllegalArgumentException("Destination outside the configured internal service");
        }
        return uri;
    }

    private ResponseEntity<byte[]> exchange(HttpMethod method, URI uri, Object body, String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("An access token is required");
        }
        try {
            RestClient.RequestBodySpec request = restClient.method(method)
                    .uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .accept(MediaType.APPLICATION_JSON, MediaType.APPLICATION_PROBLEM_JSON);
            if (body != null) {
                request.contentType(MediaType.APPLICATION_JSON).body(body);
            }
            return request.exchange((req, response) -> {
                if (response.getStatusCode().is3xxRedirection()) {
                    throw DependencyException.invalidResponse();
                }
                ResponseEntity.BodyBuilder builder = ResponseEntity.status(response.getStatusCode());
                MediaType contentType = response.getHeaders().getContentType();
                if (contentType != null) {
                    builder.contentType(contentType);
                }
                byte[] bytes = response.getBody().readAllBytes();
                return bytes.length == 0 && contentType == null ? builder.build() : builder.body(bytes);
            });
        } catch (ResourceAccessException e) {
            throw isTimeout(e) ? DependencyException.timeout(e) : DependencyException.unavailable(e);
        }
    }

    private static boolean isTimeout(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
                return true;
            }
            if (cause instanceof IOException io && io.getMessage() != null
                    && io.getMessage().toLowerCase().contains("timed out")) {
                return true;
            }
        }
        return false;
    }
}
