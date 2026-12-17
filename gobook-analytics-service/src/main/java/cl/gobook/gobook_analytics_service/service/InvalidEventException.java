package cl.gobook.gobook_analytics_service.service;

/** Evento que no cumple el contrato: error terminal, va al DLT sin reintentos. */
public class InvalidEventException extends RuntimeException {

    public InvalidEventException(String message) {
        super(message);
    }
}
