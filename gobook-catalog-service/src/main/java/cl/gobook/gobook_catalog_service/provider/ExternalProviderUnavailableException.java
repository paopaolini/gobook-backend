package cl.gobook.gobook_catalog_service.provider;

/** El proveedor externo no respondió a tiempo, limitó las solicitudes o devolvió un error. */
public class ExternalProviderUnavailableException extends RuntimeException {

    public ExternalProviderUnavailableException(String message) {
        super(message);
    }

    public ExternalProviderUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
