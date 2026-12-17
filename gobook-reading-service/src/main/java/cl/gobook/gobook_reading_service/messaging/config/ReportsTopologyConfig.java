package cl.gobook.gobook_reading_service.messaging.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Topología del dominio reports (propiedad de Reading Service).
 *
 * gobook.reports (direct) --report.generate--> gobook.reports.generate (quorum)
 *   NACK sin requeue / delivery-limit --> gobook.reports.dlx --> gobook.reports.generate.dlq
 *   reintento confirmado --> gobook.reports.retry --> gobook.reports.generate.retry (TTL)
 *   TTL vencido --> gobook.reports (report.generate), de vuelta a la cola principal.
 *
 * Dead-lettering at-least-once (requiere overflow reject-publish) en la cola
 * principal y en la de reintentos, para no perder mensajes al redirigirlos.
 */
@Configuration
@Profile("messaging")
@EnableConfigurationProperties(MessagingProperties.class)
public class ReportsTopologyConfig {

    static final String DEAD_LETTER_STRATEGY = "x-dead-letter-strategy";
    static final String AT_LEAST_ONCE = "at-least-once";

    private final MessagingProperties.Reports reports;

    public ReportsTopologyConfig(MessagingProperties properties) {
        this.reports = properties.reports();
    }

    @Bean
    public DirectExchange reportsExchange() {
        return ExchangeBuilder.directExchange(reports.exchange()).durable(true).build();
    }

    @Bean
    public DirectExchange reportsRetryExchange() {
        return ExchangeBuilder.directExchange(reports.retryExchange()).durable(true).build();
    }

    @Bean
    public DirectExchange reportsDeadLetterExchange() {
        return ExchangeBuilder.directExchange(reports.deadLetterExchange()).durable(true).build();
    }

    @Bean
    public Queue reportsQueue() {
        return QueueBuilder.durable(reports.queue())
                .quorum()
                .deadLetterExchange(reports.deadLetterExchange())
                .deadLetterRoutingKey(reports.deadLetterRoutingKey())
                .deliveryLimit(reports.deliveryLimit())
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .withArgument(DEAD_LETTER_STRATEGY, AT_LEAST_ONCE)
                .build();
    }

    @Bean
    public Queue reportsRetryQueue() {
        return QueueBuilder.durable(reports.retryQueue())
                .quorum()
                .ttl(reports.retryTtlMs())
                .deadLetterExchange(reports.exchange())
                .deadLetterRoutingKey(reports.routingKey())
                .overflow(QueueBuilder.Overflow.rejectPublish)
                .withArgument(DEAD_LETTER_STRATEGY, AT_LEAST_ONCE)
                .build();
    }

    @Bean
    public Queue reportsDeadLetterQueue() {
        // DLQ terminal sin DLX: delivery-limit desactivado (-1) para no descartar mensajes.
        return QueueBuilder.durable(reports.deadLetterQueue()).quorum().withArgument("x-delivery-limit", -1).build();
    }

    @Bean
    public Binding reportsBinding() {
        return BindingBuilder.bind(reportsQueue()).to(reportsExchange()).with(reports.routingKey());
    }

    @Bean
    public Binding reportsRetryBinding() {
        return BindingBuilder.bind(reportsRetryQueue()).to(reportsRetryExchange()).with(reports.retryRoutingKey());
    }

    @Bean
    public Binding reportsDeadLetterBinding() {
        return BindingBuilder.bind(reportsDeadLetterQueue()).to(reportsDeadLetterExchange())
                .with(reports.deadLetterRoutingKey());
    }
}
