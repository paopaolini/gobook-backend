package cl.gobook.gobook_notification_service.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import cl.gobook.gobook_notification_service.dto.NotificationEvent;

/**
 * Lógica de negocio de las notificaciones (sin dependencias de RabbitMQ).
 *
 * La entrega es simulada mediante un registro sin datos sensibles (el
 * destinatario se enmascara). Idempotencia en memoria acotada por eventId;
 * la tabla persistente de idempotencia está aplazada (deuda técnica).
 */
@Service
public class NotificationDispatcher {

    public enum Result {
        DELIVERED,
        DUPLICATE
    }

    public static final Set<String> SUPPORTED_TYPES = Set.of("REPORT_COMPLETED", "REPORT_FAILED");
    static final int MAX_REMEMBERED = 10_000;

    private static final Logger log = LoggerFactory.getLogger(NotificationDispatcher.class);

    private final Set<UUID> processed = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<UUID, Boolean>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > MAX_REMEMBERED;
                }
            }));

    /** @throws InvalidNotificationException si el evento no es procesable (terminal). */
    public Result dispatch(NotificationEvent event) {
        validate(event);
        if (processed.contains(event.eventId())) {
            log.info("Notificación duplicada ignorada: eventId={}", event.eventId());
            return Result.DUPLICATE;
        }
        log.info("Notificación entregada (simulada): type={} eventId={} resourceId={} recipient={}",
                event.type(), event.eventId(), event.resourceId(), mask(event.recipientId()));
        processed.add(event.eventId());
        return Result.DELIVERED;
    }

    static void validate(NotificationEvent event) {
        if (event == null || event.eventId() == null || event.recipientId() == null || event.resourceId() == null) {
            throw new InvalidNotificationException("faltan campos obligatorios");
        }
        if (!SUPPORTED_TYPES.contains(event.type())) {
            throw new InvalidNotificationException("tipo de notificación no admitido");
        }
    }

    static String mask(UUID id) {
        String value = id.toString();
        return value.substring(0, 4) + "****";
    }

    public static class InvalidNotificationException extends RuntimeException {
        public InvalidNotificationException(String message) {
            super(message);
        }
    }
}
