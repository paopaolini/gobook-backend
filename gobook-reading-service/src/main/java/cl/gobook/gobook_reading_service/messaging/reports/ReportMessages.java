package cl.gobook.gobook_reading_service.messaging.reports;

import java.time.Instant;
import java.util.UUID;

/**
 * Contratos JSON de los mensajes (DTO sin tipos polimórficos). No incluyen
 * JWT, contraseñas ni datos personales: solo identificadores.
 */
public final class ReportMessages {

    public static final String REPORT_REQUESTED = "REPORT_REQUESTED";
    public static final String REPORT_COMPLETED = "REPORT_COMPLETED";
    public static final String REPORT_FAILED = "REPORT_FAILED";

    private ReportMessages() {
    }

    /** Solicitud de generación (gobook.reports). eventId es inmutable entre republicaciones. */
    public record ReportRequestedMessage(UUID eventId, UUID reportId, Instant occurredAt) {
    }

    /** Evento de notificación (gobook.notifications), consumido por Notification Service. */
    public record NotificationEvent(UUID eventId, String type, UUID resourceId, UUID recipientId,
            Instant occurredAt) {
    }
}
