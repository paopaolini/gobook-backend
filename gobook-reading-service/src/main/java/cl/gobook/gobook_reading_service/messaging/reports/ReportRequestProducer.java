package cl.gobook.gobook_reading_service.messaging.reports;

import java.time.Instant;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_reading_service.dto.ReportDtos.ReportTicket;
import cl.gobook.gobook_reading_service.messaging.config.MessagingProperties;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.PublishOutcome;
import cl.gobook.gobook_reading_service.messaging.support.ReliablePublisher;

/**
 * Productor de solicitudes de informe. Se invoca después del commit de la
 * solicitud; devuelve el resultado para que el llamador marque PUBLISH_FAILED
 * si no hubo confirmación (fallo visible y reintentable).
 */
@Component
@Profile("messaging")
public class ReportRequestProducer {

    private static final Logger log = LoggerFactory.getLogger(ReportRequestProducer.class);

    private final ReliablePublisher publisher;
    private final ReportMessageCodec codec;
    private final MessagingProperties.Reports reports;

    public ReportRequestProducer(ReliablePublisher publisher, ReportMessageCodec codec, MessagingProperties properties) {
        this.publisher = publisher;
        this.codec = codec;
        this.reports = properties.reports();
    }

    public PublishOutcome publish(ReportTicket ticket) {
        ReportRequestedMessage payload = new ReportRequestedMessage(ticket.eventId(), ticket.reportId(), Instant.now());
        PublishOutcome outcome = publisher.publish(reports.exchange(), reports.routingKey(), codec.toMessage(payload));
        log.info("Solicitud de informe publicada: reportId={} eventId={} resultado={}",
                ticket.reportId(), ticket.eventId(), outcome);
        return outcome;
    }
}
