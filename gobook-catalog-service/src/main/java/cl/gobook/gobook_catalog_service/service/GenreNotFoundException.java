package cl.gobook.gobook_catalog_service.service;

/** Género inexistente; se traduce a 404 GENRE_NOT_FOUND. */
public class GenreNotFoundException extends RuntimeException {

    public GenreNotFoundException() {
        super("Genre not found.");
    }
}
