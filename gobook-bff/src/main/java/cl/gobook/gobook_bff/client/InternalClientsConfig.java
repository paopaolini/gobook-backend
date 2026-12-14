package cl.gobook.gobook_bff.client;

import java.net.http.HttpClient;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/** Clientes HTTP hacia microservicios internos (sin redirecciones). */
@Configuration
@EnableConfigurationProperties(CatalogServiceProperties.class)
public class InternalClientsConfig {

    @Bean
    CatalogClient catalogClient(CatalogServiceProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.readTimeout());

        return new CatalogClient(RestClient.builder().requestFactory(requestFactory).build(), properties.baseUri());
    }
}
