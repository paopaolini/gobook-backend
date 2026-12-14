package cl.gobook.gobook_user_service.client;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** User Service -> Catalog Service (validación de géneros favoritos). */
@Configuration
public class InternalClientsConfig {

    @Bean
    InternalServiceClient catalogServiceClient(
            @Value("${gobook.services.catalog.base-url}") String baseUrl,
            @Value("${gobook.services.catalog.connect-timeout:2s}") Duration connectTimeout,
            @Value("${gobook.services.catalog.read-timeout:5s}") Duration readTimeout) {
        return InternalServiceClient.create(baseUrl, connectTimeout, readTimeout);
    }
}
