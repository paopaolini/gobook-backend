package cl.gobook.gobook_notification_service.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Evento de notificación (contrato JSON publicado por Reading Service).
 * Solo identificadores: sin JWT, contraseñas ni datos personales.
 */
public record NotificationEvent(UUID eventId, String type, UUID resourceId, UUID recipientId, Instant occurredAt) {
}
