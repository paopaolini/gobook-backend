package cl.gobook.gobook_catalog_service.service;

/** Conflicto de unicidad (por ejemplo, nombre de género duplicado). Se traduce a 409. */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
