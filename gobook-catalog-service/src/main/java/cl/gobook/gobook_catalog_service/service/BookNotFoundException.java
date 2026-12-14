package cl.gobook.gobook_catalog_service.service;

/** El libro no existe o no está disponible para lectores (INACTIVE). */
public class BookNotFoundException extends RuntimeException {

    public BookNotFoundException() {
        super("Book not found.");
    }
}
