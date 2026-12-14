package cl.gobook.gobook_catalog_service.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import cl.gobook.gobook_catalog_service.entity.Author;
import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.entity.BookExternalIdentifier;
import cl.gobook.gobook_catalog_service.entity.Edition;
import cl.gobook.gobook_catalog_service.entity.Genre;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;
import cl.gobook.gobook_catalog_service.enums.BookStatus;
import cl.gobook.gobook_catalog_service.enums.GenreStatus;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalWork;
import cl.gobook.gobook_catalog_service.service.BookImportWriter;

/**
 * Pruebas de persistencia contra el PostgreSQL local (gobook_catalog).
 * Flyway aplica V1-V7, Hibernate valida el esquema y cada prueba se revierte.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(BookImportWriter.class)
class CatalogPersistenceTests {

    @Autowired
    private BookImportWriter importWriter;

    @Test
    void seedMigrationProvidesTwelveInitialGenres() {
        assertThat(genreRepository.findByStatusOrderByNameAsc(GenreStatus.ACTIVE))
                .extracting(Genre::getName)
                .contains("Ficción", "Fantasía", "Ciencia ficción", "Romance", "Misterio", "Terror",
                        "Aventura", "Historia", "Biografía", "Poesía", "Ensayo", "Desarrollo personal");
    }

    @Test
    void readerCatalogExcludesInactiveBooks() {
        String marker = unique("Visible");
        Genre genre = genreRepository.save(new Genre(unique("G"), null));
        Book active = new Book(marker + " active", null, null);
        active.addGenre(genre);
        Book inactive = new Book(marker + " inactive", null, null);
        inactive.addGenre(genre);
        inactive.setStatus(BookStatus.INACTIVE);
        bookRepository.saveAndFlush(active);
        bookRepository.saveAndFlush(inactive);

        assertThat(bookRepository.findDistinctByStatusAndGenresId(BookStatus.ACTIVE, genre.getId(), PAGE).getContent())
                .extracting(Book::getId).containsExactly(active.getId());
        assertThat(bookRepository.searchLocal(BookStatus.ACTIVE, "%" + marker.toLowerCase() + "%", true, "%", PAGE)
                .getContent()).extracting(Book::getId).containsExactly(active.getId());
    }

    @Test
    void localSearchFiltersByAuthorAndKeepsBooksWithoutAuthorsWhenNotFiltering() {
        String marker = unique("Search");
        String authorName = unique("Herbert");
        Book withAuthor = new Book(marker + " one", null, null);
        withAuthor.addAuthor(authorRepository.save(new Author(authorName, null)));
        bookRepository.saveAndFlush(withAuthor);
        Book withoutAuthor = bookRepository.saveAndFlush(new Book(marker + " two", null, null));

        assertThat(bookRepository.searchLocal(BookStatus.ACTIVE, "%" + marker.toLowerCase() + "%", true, "%", PAGE)
                .getTotalElements()).isEqualTo(2);
        assertThat(bookRepository.searchLocal(BookStatus.ACTIVE, "%", false, "%" + authorName.toLowerCase() + "%", PAGE)
                .getContent()).extracting(Book::getId).containsExactly(withAuthor.getId());
        assertThat(withoutAuthor.getId()).isNotNull();
    }

    @Test
    void importWriterPersistsWorkAndRejectsSecondImportOfSameExternalId() {
        String externalId = "/works/OL" + Math.abs(UUID.randomUUID().getMostSignificantBits() % 1_000_000_000L) + "W";
        ExternalWork work = new ExternalWork(externalId, unique("Imported"), "Synopsis", 1965,
                List.of("Frank Herbert", "Frank Herbert"));

        UUID bookId = importWriter.importWork(BookProviderType.OPEN_LIBRARY, work);

        Book book = bookRepository.findById(bookId).orElseThrow();
        assertThat(book.getAuthors()).hasSize(2); // autores no fusionados por nombre
        assertThat(externalIdentifierRepository.findByProviderAndExternalId(BookProviderType.OPEN_LIBRARY, externalId))
                .map(identifier -> identifier.getBook().getId()).contains(bookId);
        assertThatThrownBy(() -> importWriter.importWork(BookProviderType.OPEN_LIBRARY, work))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static final PageRequest PAGE = PageRequest.of(0, 20);

    @Autowired
    private BookRepository bookRepository;

    @Autowired
    private AuthorRepository authorRepository;

    @Autowired
    private GenreRepository genreRepository;

    @Autowired
    private BookExternalIdentifierRepository externalIdentifierRepository;

    @Autowired
    private EditionRepository editionRepository;

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private Book newBook() {
        return bookRepository.saveAndFlush(new Book(unique("Book"), null, 1954));
    }

    @Test
    void persistsBookWithAuthorsAndGenresAndQueriesThem() {
        String title = unique("The Lord of the Rings");
        String authorName = unique("Tolkien");
        Author author = authorRepository.save(new Author(authorName, null));
        Genre genre = genreRepository.save(new Genre(unique("Fantasy"), null));

        Book book = new Book(title, "Synopsis", 1954);
        book.addAuthor(author);
        book.addGenre(genre);
        book = bookRepository.saveAndFlush(book);

        assertThat(book.getStatus()).isEqualTo(BookStatus.ACTIVE);
        assertThat(bookRepository.findByTitleContainingIgnoreCase(title.toLowerCase(), PAGE).getContent())
                .extracting(Book::getId).containsExactly(book.getId());
        assertThat(bookRepository.findDistinctByAuthorsNameContainingIgnoreCase(authorName, PAGE).getContent())
                .extracting(Book::getId).containsExactly(book.getId());
        assertThat(bookRepository.findDistinctByGenresId(genre.getId(), PAGE).getContent())
                .extracting(Book::getId).containsExactly(book.getId());
    }

    @Test
    void allowsAuthorsWithSameName() {
        String name = unique("Same Name");

        authorRepository.saveAndFlush(new Author(name, null));
        authorRepository.saveAndFlush(new Author(name, null));

        assertThat(authorRepository.findAll()).filteredOn(a -> a.getName().equals(name)).hasSize(2);
    }

    @Test
    void persistsGenreAndRejectsDuplicatedName() {
        String name = unique("Mystery");
        Genre genre = genreRepository.saveAndFlush(new Genre(name, "Desc"));

        assertThat(genre.getStatus()).isEqualTo(GenreStatus.ACTIVE);
        assertThat(genreRepository.existsByName(name)).isTrue();
        assertThat(genreRepository.findByStatusOrderByNameAsc(GenreStatus.ACTIVE))
                .extracting(Genre::getId).contains(genre.getId());

        assertThatThrownBy(() -> genreRepository.saveAndFlush(new Genre(name, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void findsExternalIdentifierAndRejectsDuplicates() {
        Book book = newBook();
        String externalId = "/works/" + unique("OL");

        externalIdentifierRepository.saveAndFlush(
                new BookExternalIdentifier(book, BookProviderType.OPEN_LIBRARY, externalId));

        assertThat(externalIdentifierRepository.findByProviderAndExternalId(BookProviderType.OPEN_LIBRARY, externalId))
                .map(identifier -> identifier.getBook().getId()).contains(book.getId());
        assertThat(externalIdentifierRepository.findByBookId(book.getId())).hasSize(1);

        Book otherBook = newBook();
        assertThatThrownBy(() -> externalIdentifierRepository.saveAndFlush(
                new BookExternalIdentifier(otherBook, BookProviderType.OPEN_LIBRARY, externalId)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void persistsEditionsWithAndWithoutExternalIdentifier() {
        Book book = newBook();
        String externalId = "/books/" + unique("OL");

        Edition external = new Edition(book, BookProviderType.OPEN_LIBRARY, externalId);
        external.setIsbn("9780261103252");
        external.setPageCount(1216);
        external.setPublicationDateText("1991");
        editionRepository.saveAndFlush(external);

        editionRepository.saveAndFlush(new Edition(book, null, null));

        assertThat(editionRepository.findByBookId(book.getId())).hasSize(2);
        assertThat(editionRepository.findByProviderAndExternalId(BookProviderType.OPEN_LIBRARY, externalId))
                .isPresent();
    }

    @Test
    void rejectsNonPositivePageCount() {
        Edition edition = new Edition(newBook(), null, null);
        edition.setPageCount(0);

        assertThatThrownBy(() -> editionRepository.saveAndFlush(edition))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsProviderWithoutExternalId() {
        Edition edition = new Edition(newBook(), BookProviderType.OPEN_LIBRARY, null);

        assertThatThrownBy(() -> editionRepository.saveAndFlush(edition))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicatedExternalEdition() {
        String externalId = "/books/" + unique("OL");
        editionRepository.saveAndFlush(new Edition(newBook(), BookProviderType.OPEN_LIBRARY, externalId));

        Edition duplicate = new Edition(newBook(), BookProviderType.OPEN_LIBRARY, externalId);

        assertThatThrownBy(() -> editionRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
