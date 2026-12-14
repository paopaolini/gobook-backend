package cl.gobook.gobook_catalog_service.provider;

/** La obra solicitada no existe en el proveedor externo. */
public class ExternalWorkNotFoundException extends RuntimeException {

    public ExternalWorkNotFoundException(String workId) {
        super("External work not found: " + workId);
    }
}
