package cl.gobook.gobook_reading_service.messaging.reports;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler;
import cl.gobook.gobook_reading_service.messaging.support.TerminalMessageException;
import cl.gobook.gobook_reading_service.service.ReportService;

/**
 * Consumidor del dominio reports (ACK manual). Rutas diferenciadas:
 * - éxito o duplicado ya procesado: ACK;
 * - mensaje inválido o informe inexistente (terminal): NACK sin requeue -> DLQ;
 * - error transitorio: reintento confirmado vía cola TTL; agotado -> DLQ.
 */
@Component
@Profile("messaging")
public class ReportRequestListener {

    private static final Logger log = LoggerFactory.getLogger(ReportRequestListener.class);

    private final ReportMessageCodec codec;
    private final ReportService reportService;
    private final ReportNotificationPublisher notificationPublisher;
    private final DeliveryFailureHandler failureHandler;

    public ReportRequestListener(ReportMessageCodec codec, ReportService reportService,
            ReportNotificationPublisher notificationPublisher, DeliveryFailureHandler failureHandler) {
        this.codec = codec;
        this.reportService = reportService;
        this.notificationPublisher = notificationPublisher;
        this.failureHandler = failureHandler;
    }

    @RabbitListener(id = "reportGenerationListener", queues = "${gobook.messaging.reports.queue}")
    public void onMessage(Message message, Channel channel) {
        ReportRequestedMessage request;
        try {
            request = codec.readRequest(message);
        } catch (TerminalMessageException e) {
            failureHandler.deadLetter(channel, message, e.getMessage());
            return;
        }

        GenerationResult result;
        try {
            result = reportService.generate(request.reportId());
        } catch (RuntimeException e) {
            failureHandler.retryOrDeadLetter(channel, message, e.getClass().getSimpleName());
            return;
        }

        switch (result.outcome()) {
            case NOT_FOUND -> failureHandler.deadLetter(channel, message, "informe inexistente");
            case ALREADY_PROCESSED -> {
                log.info("Entrega duplicada ignorada (idempotencia): reportId={} eventId={}",
                        request.reportId(), request.eventId());
                failureHandler.ack(channel, message);
            }
            case COMPLETED -> {
                log.info("Informe generado: reportId={} eventId={}", request.reportId(), request.eventId());
                notificationPublisher.reportCompleted(result.reportId(), result.userId());
                failureHandler.ack(channel, message);
            }
        }
    }
}
