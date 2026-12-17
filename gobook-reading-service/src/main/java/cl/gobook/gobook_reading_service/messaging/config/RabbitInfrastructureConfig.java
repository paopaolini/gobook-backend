package cl.gobook.gobook_reading_service.messaging.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler;
import cl.gobook.gobook_reading_service.messaging.support.ReliablePublisher;

/**
 * Infraestructura AMQP común. Conexión, confirms, returns, mandatory y ACK
 * manual se definen en application-messaging.properties; aquí solo se añaden
 * el registro de mensajes devueltos y los componentes de fiabilidad.
 * Los logs incluyen identificadores y routing, nunca el contenido.
 */
@Configuration
@Profile("messaging")
public class RabbitInfrastructureConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitInfrastructureConfig.class);

    @Bean
    RabbitTemplateCustomizer returnsLoggingCustomizer() {
        return template -> template.setReturnsCallback(returned -> log.warn(
                "Mensaje no enrutado: exchange={} routingKey={} replyCode={} messageId={}",
                returned.getExchange(), returned.getRoutingKey(), returned.getReplyCode(),
                returned.getMessage().getMessageProperties().getMessageId()));
    }

    @Bean
    ReliablePublisher reliablePublisher(RabbitTemplate rabbitTemplate, MessagingProperties properties) {
        return new ReliablePublisher(rabbitTemplate, properties.confirmTimeout());
    }

    @Bean
    DeliveryFailureHandler reportsDeliveryFailureHandler(ReliablePublisher publisher, MessagingProperties properties) {
        MessagingProperties.Reports reports = properties.reports();
        return new DeliveryFailureHandler(publisher, reports.retryExchange(), reports.retryRoutingKey(),
                reports.maxRetries());
    }
}
