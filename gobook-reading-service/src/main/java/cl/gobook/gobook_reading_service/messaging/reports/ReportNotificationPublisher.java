package cl.gobook.gobook_reading_service.messaging.reports;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_reading_service.messaging.config.MessagingProperties;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.NotificationEvent;
import cl.gobook.gobook_reading_service.messaging.support.PublishOutcome;
import cl.gobook.gobook_reading_service.messaging.support.ReliablePublisher;

/**
 * Publica eventos de notificación al dominio notifications (best-effort,
 * confirmado). El eventId es determinista por informe y tipo: una entrega
 * duplicada produce el mismo eventId y el consumidor puede descartarla.
 * Un fallo se registra y no altera el estado del informe.
 */
@Component
@Profile("messaging")
public class ReportNotificationPublisher {

    private static final Logger log = LoggerFactory.getLogger(ReportNotificationPublisher.class);

    private final ReliablePublisher publisher;
    private final ReportMessageCodec codec;
    private final MessagingProperties.Notifications notifications;

    public ReportNotificationPublisher(ReliablePublisher publisher, ReportMessageCodec codec,
            MessagingProperties properties) {
        this.publisher = publisher;
        this.codec = codec;
        this.notifications = properties.notifications();
    }

    public PublishOutcome reportCompleted(UUID reportId, UUID userId) {
        return publish(ReportMessages.REPORT_COMPLETED, notifications.reportCompletedRoutingKey(), reportId, userId);
    }

    public PublishOutcome reportFailed(UUID reportId, UUID userId) {
        return publish(ReportMessages.REPORT_FAILED, notifications.reportFailedRoutingKey(), reportId, userId);
    }

    static UUID eventIdFor(String type, UUID reportId) {
        return UUID.nameUUIDFromBytes((type + ":" + reportId).getBytes(StandardCharsets.UTF_8));
    }

    private PublishOutcome publish(String type, String routingKey, UUID reportId, UUID userId) {
        NotificationEvent event = new NotificationEvent(eventIdFor(type, reportId), type, reportId, userId,
                Instant.now());
        PublishOutcome outcome = publisher.publish(notifications.exchange(), routingKey, codec.toMessage(event));
        if (!outcome.isConfirmed()) {
            log.warn("Notificación no confirmada: type={} reportId={} resultado={}", type, reportId, outcome);
        }
        return outcome;
    }
}
