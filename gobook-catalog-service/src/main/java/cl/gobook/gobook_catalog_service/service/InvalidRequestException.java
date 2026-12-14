package cl.gobook.gobook_catalog_service.service;

/** Parámetros de solicitud inválidos (HTTP 400, código INVALID_REQUEST). */
public class InvalidRequestException extends RuntimeException {

    public InvalidRequestException(String message) {
        super(message);
    }
}
