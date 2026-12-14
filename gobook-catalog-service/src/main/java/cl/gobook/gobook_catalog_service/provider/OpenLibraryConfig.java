package cl.gobook.gobook_catalog_service.provider;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Cliente HTTP exclusivo de Open Library. Es independiente de cualquier
 * contexto de seguridad: nunca adjunta el Access Token de goBook.
 * No sigue redirecciones.
 */
@Configuration
@EnableConfigurationProperties(OpenLibraryProperties.class)
public class OpenLibraryConfig {

    @Bean
    RequestRateLimiter openLibraryRateLimiter(OpenLibraryProperties properties) {
        return new RequestRateLimiter(properties.permitsPerSecond());
    }

    @Bean
    BookProvider bookProvider(OpenLibraryProperties properties, RequestRateLimiter openLibraryRateLimiter) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        RestClient restClient = OpenLibraryAdapter.configure(RestClient.builder(), properties)
                .requestFactory(requestFactory)
                .build();
        return new OpenLibraryAdapter(restClient, properties, openLibraryRateLimiter);
    }
}
