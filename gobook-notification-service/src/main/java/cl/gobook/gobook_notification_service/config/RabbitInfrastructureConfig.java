package cl.gobook.gobook_notification_service.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import cl.gobook.gobook_notification_service.support.DeliveryFailureHandler;
import cl.gobook.gobook_notification_service.support.ReliablePublisher;

/** Componentes de fiabilidad; los logs incluyen identificadores y routing, nunca el contenido. */
@Configuration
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
    ReliablePublisher reliablePublisher(RabbitTemplate rabbitTemplate, NotificationMessagingProperties properties) {
        return new ReliablePublisher(rabbitTemplate, properties.confirmTimeout());
    }

    @Bean
    DeliveryFailureHandler notificationsDeliveryFailureHandler(ReliablePublisher publisher,
            NotificationMessagingProperties properties) {
        NotificationMessagingProperties.Notifications n = properties.notifications();
        return new DeliveryFailureHandler(publisher, n.retryExchange(), n.retryRoutingKey(), n.maxRetries());
    }
}
