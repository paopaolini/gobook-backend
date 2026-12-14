package cl.gobook.gobook_catalog_service.service;

import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import cl.gobook.gobook_catalog_service.entity.Author;
import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.entity.BookExternalIdentifier;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalWork;
import cl.gobook.gobook_catalog_service.repository.AuthorRepository;
import cl.gobook.gobook_catalog_service.repository.BookExternalIdentifierRepository;
import cl.gobook.gobook_catalog_service.repository.BookRepository;

/**
 * Persistencia atómica de una obra importada: libro, autores e identificador
 * externo en una sola transacción local. Si otra solicitud importó la misma
 * obra en paralelo, UNIQUE(provider, external_id) provoca una
 * DataIntegrityViolationException y se revierte todo (sin datos huérfanos).
 *
 * Los autores se crean por obra y nunca se fusionan por coincidencia de
 * nombre (deuda técnica aceptada: posibles autores duplicados).
 */
@Component
public class BookImportWriter {

    private final BookRepository bookRepository;
    private final AuthorRepository authorRepository;
    private final BookExternalIdentifierRepository externalIdentifierRepository;

    public BookImportWriter(
            BookRepository bookRepository,
            AuthorRepository authorRepository,
            BookExternalIdentifierRepository externalIdentifierRepository) {
        this.bookRepository = bookRepository;
        this.authorRepository = authorRepository;
        this.externalIdentifierRepository = externalIdentifierRepository;
    }

    @Transactional
    public UUID importWork(BookProviderType provider, ExternalWork work) {
        Book book = new Book(work.title(), work.synopsis(), work.firstPublishYear());
        for (String name : work.authorNames()) {
            book.addAuthor(authorRepository.save(new Author(name, null)));
        }
        book = bookRepository.save(book);
        externalIdentifierRepository.saveAndFlush(new BookExternalIdentifier(book, provider, work.externalId()));
        return book.getId();
    }
}
