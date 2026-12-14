package cl.gobook.gobook_reading_service.client;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;

import cl.gobook.gobook_reading_service.service.ApiException;

/**
 * Cliente hacia otro microservicio interno (patrón del Sprint 5).
 * Reenvía el Access Token original solo al origen configurado, con rutas
 * fijas /api/v1/, sin redirecciones; el servicio destino revalida el JWT.
 */
public class InternalServiceClient {

    private final RestClient restClient;
    private final URI baseUri;

    public InternalServiceClient(RestClient restClient, URI baseUri) {
        this.restClient = restClient;
        this.baseUri = baseUri;
    }

    public static InternalServiceClient create(String baseUrl, Duration connectTimeout, Duration readTimeout) {
        URI uri = URI.create(baseUrl);
        if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme())) || uri.getHost() == null) {
            throw new IllegalArgumentException("Internal service URL must be an absolute http(s) origin");
        }
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(readTimeout);
        return new InternalServiceClient(RestClient.builder().requestFactory(factory).build(),
                URI.create(uri.getScheme() + "://" + uri.getRawAuthority()));
    }

    public <T> T get(String pathTemplate, Map<String, ?> variables, ParameterizedTypeReference<T> type, String token) {
        if (pathTemplate == null || !pathTemplate.startsWith("/api/v1/") || pathTemplate.contains("..")) {
            throw new IllegalArgumentException("Only fixed /api/v1/ path templates are allowed");
        }
        URI uri = UriComponentsBuilder.fromUri(baseUri).path(pathTemplate).encode().buildAndExpand(variables).toUri();
        if (!Objects.equals(uri.getRawAuthority(), baseUri.getRawAuthority())) {
            throw new IllegalArgumentException("Destination outside the configured internal service");
        }
        try {
            return restClient.get().uri(uri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .accept(MediaType.APPLICATION_JSON)
                    .retrieve()
                    .body(type);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().is3xxRedirection() || e.getStatusCode().is5xxServerError()) {
                throw unavailable();
            }
            throw new DependencyStatusException(e.getStatusCode().value());
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "An internal service is temporarily unavailable.");
    }

    /** Respuesta 4xx del servicio destino; el llamador decide cómo traducirla. */
    public static class DependencyStatusException extends RuntimeException {
        private final int status;

        public DependencyStatusException(int status) {
            super("Internal service responded " + status);
            this.status = status;
        }

        public int status() {
            return status;
        }
    }
}
