package cl.gobook.gobook_reading_service.messaging.support;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

/**
 * Publicación con publisher confirms correlacionados y detección de mensajes
 * no enrutados (mandatory + returns). Cada resultado se distingue de forma
 * explícita; quien llama decide cómo tratar NACK, return o timeout.
 */
public class ReliablePublisher {

    private static final Logger log = LoggerFactory.getLogger(ReliablePublisher.class);

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    public ReliablePublisher(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    public PublishOutcome publish(String exchange, String routingKey, Message message) {
        String messageId = message.getMessageProperties().getMessageId();
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        try {
            rabbitTemplate.send(exchange, routingKey, message, correlation);
        } catch (AmqpException e) {
            log.warn("Fallo al enviar: exchange={} routingKey={} messageId={} causa={}",
                    exchange, routingKey, messageId, e.getClass().getSimpleName());
            return PublishOutcome.ERROR;
        }
        try {
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
            if (!confirm.ack()) {
                log.warn("NACK del broker: exchange={} routingKey={} messageId={}", exchange, routingKey, messageId);
                return PublishOutcome.NACKED;
            }
            if (correlation.getReturned() != null) {
                // El return llega antes del confirm: el ack no implica entrega a una cola.
                return PublishOutcome.RETURNED;
            }
            return PublishOutcome.CONFIRMED;
        } catch (TimeoutException e) {
            log.warn("Confirmación incierta (timeout): exchange={} routingKey={} messageId={}",
                    exchange, routingKey, messageId);
            return PublishOutcome.TIMEOUT;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return PublishOutcome.TIMEOUT;
        } catch (ExecutionException e) {
            log.warn("Fallo de confirmación: messageId={} causa={}", messageId, e.getCause().getClass().getSimpleName());
            return PublishOutcome.ERROR;
        }
    }
}
