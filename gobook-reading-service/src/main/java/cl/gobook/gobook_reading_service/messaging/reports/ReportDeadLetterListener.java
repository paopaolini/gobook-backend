package cl.gobook.gobook_reading_service.messaging.reports;

import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler;
import cl.gobook.gobook_reading_service.messaging.support.TerminalMessageException;
import cl.gobook.gobook_reading_service.service.ReportService;

/**
 * Consumidor de la DLQ de informes: registra el motivo (sin el contenido),
 * marca el informe como FAILED (estado visible) y notifica el fallo.
 * Un mensaje ilegible solo se registra. Ante un error de base de datos se
 * devuelve a la DLQ (requeue; la DLQ no tiene delivery-limit).
 */
@Component
@Profile("messaging")
public class ReportDeadLetterListener {

    private static final Logger log = LoggerFactory.getLogger(ReportDeadLetterListener.class);

    private final ReportMessageCodec codec;
    private final ReportService reportService;
    private final ReportNotificationPublisher notificationPublisher;

    public ReportDeadLetterListener(ReportMessageCodec codec, ReportService reportService,
            ReportNotificationPublisher notificationPublisher) {
        this.codec = codec;
        this.reportService = reportService;
        this.notificationPublisher = notificationPublisher;
    }

    @RabbitListener(id = "reportDeadLetterListener", queues = "${gobook.messaging.reports.dead-letter-queue}")
    public void onDeadLetter(Message message, Channel channel) throws IOException {
        Map<String, Object> headers = message.getMessageProperties().getHeaders();
        long tag = message.getMessageProperties().getDeliveryTag();
        log.error("DLQ informes: messageId={} motivo={} colaOrigen={} intento={}",
                message.getMessageProperties().getMessageId(), headers.get("x-first-death-reason"),
                headers.get("x-first-death-queue"), headers.get(DeliveryFailureHandler.ATTEMPT_HEADER));

        ReportRequestedMessage request;
        try {
            request = codec.readRequest(message);
        } catch (TerminalMessageException e) {
            log.error("DLQ informes: mensaje ilegible ({}); solo se registra", e.getMessage());
            ackIfOpen(channel, tag);
            return;
        }
        try {
            Optional<UUID> userId = reportService.markFailed(request.reportId(),
                    "Processing failed: " + headers.getOrDefault("x-first-death-reason", "unknown"));
            userId.ifPresent(user -> notificationPublisher.reportFailed(request.reportId(), user));
            ackIfOpen(channel, tag);
        } catch (RuntimeException e) {
            log.warn("DLQ informes: no se pudo marcar FAILED reportId={} causa={}; se reintentará",
                    request.reportId(), e.getClass().getSimpleName());
            if (channel.isOpen()) {
                channel.basicNack(tag, false, true);
            }
        }
    }

    private static void ackIfOpen(Channel channel, long tag) throws IOException {
        if (channel.isOpen()) {
            channel.basicAck(tag, false);
        }
    }
}
