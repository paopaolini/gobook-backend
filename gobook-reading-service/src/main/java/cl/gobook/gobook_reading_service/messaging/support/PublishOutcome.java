package cl.gobook.gobook_reading_service.messaging.support;

/**
 * Resultado de una publicación con publisher confirms.
 *
 * CONFIRMED: el broker confirmó (ack) y el mensaje fue enrutado.
 * NACKED: el broker rechazó el mensaje (p. ej. reject-publish por cola llena).
 * RETURNED: sin cola de destino (mandatory); el mensaje no se encoló.
 * TIMEOUT: resultado incierto; puede haberse encolado (posible duplicado).
 * ERROR: fallo de envío o de canal antes de obtener confirmación.
 */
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
