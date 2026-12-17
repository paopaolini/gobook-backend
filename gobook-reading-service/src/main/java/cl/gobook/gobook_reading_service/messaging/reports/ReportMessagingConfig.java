package cl.gobook.gobook_reading_service.messaging.reports;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import tools.jackson.databind.json.JsonMapper;

@Configuration
@Profile("messaging")
public class ReportMessagingConfig {

    @Bean
    ReportMessageCodec reportMessageCodec(JsonMapper jsonMapper) {
        return new ReportMessageCodec(jsonMapper);
    }
}
