package cl.gobook.gobook_notification_service.support;

/** Resultado de una publicación con publisher confirms (ver Reading Service). */
public enum PublishOutcome {
    CONFIRMED,
    NACKED,
    RETURNED,
    TIMEOUT,
    ERROR;

    public boolean isConfirmed() {
        return this == CONFIRMED;
    }
}
