package cl.gobook.gobook_notification_service.listener;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_notification_service.dto.NotificationEvent;
import cl.gobook.gobook_notification_service.service.NotificationDispatcher;
import cl.gobook.gobook_notification_service.service.NotificationDispatcher.InvalidNotificationException;
import cl.gobook.gobook_notification_service.support.DeliveryFailureHandler;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Consumidor del dominio notifications (ACK manual). Rutas diferenciadas:
 * éxito o duplicado -> ACK; mensaje inválido o tipo no admitido -> DLQ;
 * error transitorio -> reintento confirmado vía cola TTL; agotado -> DLQ.
 */
@Component
public class NotificationListener {

    static final int MAX_BODY_BYTES = 16 * 1024;

    private final JsonMapper jsonMapper;
    private final NotificationDispatcher dispatcher;
    private final DeliveryFailureHandler failureHandler;

    public NotificationListener(JsonMapper jsonMapper, NotificationDispatcher dispatcher,
            DeliveryFailureHandler failureHandler) {
        this.jsonMapper = jsonMapper;
        this.dispatcher = dispatcher;
        this.failureHandler = failureHandler;
    }

    @RabbitListener(id = "notificationDispatchListener", queues = "${gobook.messaging.notifications.queue}")
    public void onMessage(Message message, Channel channel) {
        NotificationEvent event;
        try {
            event = read(message);
            dispatcher.dispatch(event);
        } catch (InvalidNotificationException e) {
            failureHandler.deadLetter(channel, message, e.getMessage());
            return;
        } catch (RuntimeException e) {
            failureHandler.retryOrDeadLetter(channel, message, e.getClass().getSimpleName());
            return;
        }
        failureHandler.ack(channel, message);
    }

    NotificationEvent read(Message message) {
        if (!MessageProperties.CONTENT_TYPE_JSON.equals(message.getMessageProperties().getContentType())) {
            throw new InvalidNotificationException("content-type no admitido");
        }
        byte[] body = message.getBody();
        if (body == null || body.length == 0 || body.length > MAX_BODY_BYTES) {
            throw new InvalidNotificationException("cuerpo vacío o demasiado grande");
        }
        try {
            return jsonMapper.readValue(body, NotificationEvent.class);
        } catch (JacksonException e) {
            throw new InvalidNotificationException("JSON inválido");
        }
    }
}
