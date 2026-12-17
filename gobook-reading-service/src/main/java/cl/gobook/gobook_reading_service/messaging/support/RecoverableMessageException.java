package cl.gobook.gobook_reading_service.messaging.support;

/** Error transitorio: el mensaje se reintenta mediante la cola de reintentos (TTL). */
public class RecoverableMessageException extends RuntimeException {

    public RecoverableMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
