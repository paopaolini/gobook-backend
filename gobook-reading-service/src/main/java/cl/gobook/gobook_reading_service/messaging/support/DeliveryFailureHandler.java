package cl.gobook.gobook_reading_service.messaging.support;

import java.io.IOException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;

import com.rabbitmq.client.Channel;

/**
 * Decisiones explícitas de ACK/NACK con ACK manual (sin interceptor de
 * reintentos de Spring):
 *
 * - ack: solo tras éxito o tras una republicación confirmada y enrutada.
 * - deadLetter: NACK sin requeue; el broker lo enruta a la DLQ (DLX).
 * - retryOrDeadLetter: si quedan intentos, republica en el exchange de
 *   reintentos con x-gobook-attempt + 1 y, confirmado, hace ACK del original.
 *   Si la republicación no se confirma, NACK con requeue (no se pierde; el
 *   delivery-limit de la quorum queue acota el ciclo). Agotados, a la DLQ.
 * - Nunca se hace ACK/NACK sobre un canal cerrado: el broker reentrega.
 */
public class DeliveryFailureHandler {

    public static final String ATTEMPT_HEADER = "x-gobook-attempt";

    public enum Decision {
        ACKED,
        RETRY_SCHEDULED,
        REQUEUED,
        DEAD_LETTERED,
        CHANNEL_CLOSED
    }

    private static final Logger log = LoggerFactory.getLogger(DeliveryFailureHandler.class);

    private final ReliablePublisher publisher;
    private final String retryExchange;
    private final String retryRoutingKey;
    private final int maxRetries;

    public DeliveryFailureHandler(ReliablePublisher publisher, String retryExchange, String retryRoutingKey,
            int maxRetries) {
        this.publisher = publisher;
        this.retryExchange = retryExchange;
        this.retryRoutingKey = retryRoutingKey;
        this.maxRetries = maxRetries;
    }

    public Decision ack(Channel channel, Message message) {
        long tag = message.getMessageProperties().getDeliveryTag();
        return execute(channel, "ACK", message, () -> channel.basicAck(tag, false), Decision.ACKED);
    }

    public Decision deadLetter(Channel channel, Message message, String reason) {
        long tag = message.getMessageProperties().getDeliveryTag();
        log.warn("Mensaje enviado a DLQ: messageId={} motivo={}", messageId(message), reason);
        return execute(channel, "NACK", message, () -> channel.basicNack(tag, false, false), Decision.DEAD_LETTERED);
    }

    public Decision retryOrDeadLetter(Channel channel, Message message, String reason) {
        Integer attempt = attemptOf(message);
        if (attempt == null) {
            return deadLetter(channel, message, "cabecera " + ATTEMPT_HEADER + " inválida");
        }
        if (attempt >= maxRetries) {
            return deadLetter(channel, message, "reintentos agotados (" + attempt + "/" + maxRetries + "): " + reason);
        }
        if (!channel.isOpen()) {
            log.warn("Canal cerrado antes de reintentar: messageId={}; el broker reentregará", messageId(message));
            return Decision.CHANNEL_CLOSED;
        }
        PublishOutcome outcome = publisher.publish(retryExchange, retryRoutingKey, retryCopy(message, attempt + 1));
        if (outcome.isConfirmed()) {
            log.info("Reintento {} de {} programado: messageId={} motivo={}",
                    attempt + 1, maxRetries, messageId(message), reason);
            return ack(channel, message) == Decision.ACKED ? Decision.RETRY_SCHEDULED : Decision.CHANNEL_CLOSED;
        }
        long tag = message.getMessageProperties().getDeliveryTag();
        log.warn("Republicación no confirmada ({}): messageId={}; NACK con requeue", outcome, messageId(message));
        return execute(channel, "NACK requeue", message, () -> channel.basicNack(tag, false, true), Decision.REQUEUED);
    }

    /** Intento actual: ausente = 0; no numérico o negativo = inválido (null). */
    static Integer attemptOf(Message message) {
        Object value = message.getMessageProperties().getHeaders().get(ATTEMPT_HEADER);
        if (value == null) {
            return 0;
        }
        if (!(value instanceof Number number) || number.longValue() < 0 || number.longValue() > 1000) {
            return null;
        }
        return number.intValue();
    }

    /** Copia con eventId (messageId) y cuerpo intactos; sin cabeceras x- del broker. */
    static Message retryCopy(Message message, int nextAttempt) {
        Message copy = MessageBuilder.fromClonedMessage(message).build();
        MessageProperties props = copy.getMessageProperties();
        props.getHeaders().keySet().removeIf(h -> h.startsWith("x-") && !ATTEMPT_HEADER.equals(h));
        props.setHeader(ATTEMPT_HEADER, nextAttempt);
        return copy;
    }

    private Decision execute(Channel channel, String operation, Message message, ChannelAction action,
            Decision success) {
        if (!channel.isOpen()) {
            log.warn("Canal cerrado: {} omitido para messageId={}; el broker reentregará", operation, messageId(message));
            return Decision.CHANNEL_CLOSED;
        }
        try {
            action.run();
            return success;
        } catch (IOException | RuntimeException e) {
            log.warn("Fallo al ejecutar {}: messageId={} causa={}", operation, messageId(message),
                    e.getClass().getSimpleName());
            return Decision.CHANNEL_CLOSED;
        }
    }

    private static String messageId(Message message) {
        return message.getMessageProperties().getMessageId();
    }

    @FunctionalInterface
    private interface ChannelAction {
        void run() throws IOException;
    }
}
