package cl.gobook.gobook_notification_service.listener;

import java.io.IOException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_notification_service.support.DeliveryFailureHandler;

/**
 * Consumidor de la DLQ de notificaciones: registra el motivo del fallo
 * (sin el contenido del mensaje) y confirma. El reenvío manual está aplazado.
 */
@Component
public class NotificationDeadLetterListener {

    private static final Logger log = LoggerFactory.getLogger(NotificationDeadLetterListener.class);

    @RabbitListener(id = "notificationDeadLetterListener",
            queues = "${gobook.messaging.notifications.dead-letter-queue}")
    public void onDeadLetter(Message message, Channel channel) throws IOException {
        Map<String, Object> headers = message.getMessageProperties().getHeaders();
        log.error("DLQ notificaciones: messageId={} type={} motivo={} colaOrigen={} intento={}",
                message.getMessageProperties().getMessageId(), message.getMessageProperties().getType(),
                headers.get("x-first-death-reason"), headers.get("x-first-death-queue"),
                headers.get(DeliveryFailureHandler.ATTEMPT_HEADER));
        if (channel.isOpen()) {
            channel.basicAck(message.getMessageProperties().getDeliveryTag(), false);
        }
    }
}
