package cl.gobook.gobook_reading_service.messaging.support;

/** Error permanente (mensaje inválido o recurso inexistente): NACK sin requeue hacia la DLQ. */
public class TerminalMessageException extends RuntimeException {

    public TerminalMessageException(String message) {
        super(message);
    }

    public TerminalMessageException(String message, Throwable cause) {
        super(message, cause);
    }
}
