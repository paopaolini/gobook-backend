package cl.gobook.gobook_notification_service.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Topología del dominio notifications (propiedad de Notification Service).
 *
 * gobook.notifications (topic) --notification.#--> gobook.notifications.dispatch (quorum)
 *   NACK sin requeue / delivery-limit --> gobook.notifications.dlx --> gobook.notifications.dispatch.dlq
 *   reintento confirmado --> gobook.notifications.retry --> gobook.notifications.dispatch.retry (TTL)
 *   TTL vencido --> gobook.notifications (notification.retry), de vuelta a la cola principal.
 */
@Configuration
@EnableConfigurationProperties(NotificationMessagingProperties.class)
public class NotificationsTopologyConfig {

    static final String DEAD_LETTER_STRATEGY = "x-dead-letter-strategy";
    static final String AT_LEAST_ONCE = "at-least-once";

    private final NotificationMessagingProperties.Notifications n;

    public NotificationsTopologyConfig(NotificationMessagingProperties properties) {
        this.n = properties.notifications();
    }

    @Bean
    public TopicExchange notificationsExchange() {
        return ExchangeBuilder.topicExchange(n.exchange()).durable(true).build();
    }

    @Bean
    public DirectExchange notificationsRetryExchange() {
        return ExchangeBuilder.directExchange(n.retryExchange()).durable(true).build();
    }

    @Bean
    public DirectExchange notificationsDeadLetterExchange() {
        return ExchangeBuilder.directExchange(n.deadLetterExchange()).durable(true).build();
    }

    @Bean
    public Queue notificationsQueue() {
        return QueueBuilder.durable(n.queue())
                .quorum()
                .deadLetterExchange(n.deadLetterExchange())
                .deadLetterRoutingKey(n.deadLetterRoutingKey())
                .deliveryLimit(n.deliveryLimit())
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .withArgument(DEAD_LETTER_STRATEGY, AT_LEAST_ONCE)
                .build();
    }

    @Bean
    public Queue notificationsRetryQueue() {
        return QueueBuilder.durable(n.retryQueue())
                .quorum()
                .ttl(n.retryTtlMs())
                .deadLetterExchange(n.exchange())
                .deadLetterRoutingKey(n.retryReturnRoutingKey())
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .withArgument(DEAD_LETTER_STRATEGY, AT_LEAST_ONCE)
                .build();
    }

    @Bean
    public Queue notificationsDeadLetterQueue() {
        // DLQ terminal sin DLX: delivery-limit desactivado (-1) para no descartar mensajes.
        return QueueBuilder.durable(n.deadLetterQueue()).quorum().withArgument("x-delivery-limit", -1).build();
    }

    @Bean
    public Binding notificationsBinding() {
        return BindingBuilder.bind(notificationsQueue()).to(notificationsExchange()).with(n.bindingPattern());
    }

    @Bean
    public Binding notificationsRetryBinding() {
        return BindingBuilder.bind(notificationsRetryQueue()).to(notificationsRetryExchange())
                .with(n.retryRoutingKey());
    }

    @Bean
    public Binding notificationsDeadLetterBinding() {
        return BindingBuilder.bind(notificationsDeadLetterQueue()).to(notificationsDeadLetterExchange())
                .with(n.deadLetterRoutingKey());
    }
}
