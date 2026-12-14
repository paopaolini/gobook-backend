package cl.gobook.gobook_catalog_service.service;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.AuthorResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookDetailResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookSearchResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookSearchResult;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.EditionResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ExternalAuthorResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ExternalIdentifierResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ExternalSearchSection;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.GenreResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.PageResponse;
import cl.gobook.gobook_catalog_service.entity.Author;
import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.entity.BookExternalIdentifier;
import cl.gobook.gobook_catalog_service.entity.Genre;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;
import cl.gobook.gobook_catalog_service.enums.BookStatus;
import cl.gobook.gobook_catalog_service.enums.GenreStatus;
import cl.gobook.gobook_catalog_service.provider.BookProvider;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalBook;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalSearchPage;
import cl.gobook.gobook_catalog_service.provider.ExternalProviderUnavailableException;
import cl.gobook.gobook_catalog_service.repository.BookExternalIdentifierRepository;
import cl.gobook.gobook_catalog_service.repository.BookRepository;
import cl.gobook.gobook_catalog_service.repository.EditionRepository;
import cl.gobook.gobook_catalog_service.repository.GenreRepository;

/**
 * Consultas del catálogo para lectores (API-005 a API-008).
 * Solo se exponen libros ACTIVE y géneros ACTIVE.
 */
@Service
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);
    private static final int MAX_CRITERIA_LENGTH = 200;

    private final BookRepository bookRepository;
    private final GenreRepository genreRepository;
    private final EditionRepository editionRepository;
    private final BookExternalIdentifierRepository externalIdentifierRepository;
    private final BookProvider bookProvider;
    private final TransactionTemplate readOnlyTransaction;

    public CatalogService(
            BookRepository bookRepository,
            GenreRepository genreRepository,
            EditionRepository editionRepository,
            BookExternalIdentifierRepository externalIdentifierRepository,
            BookProvider bookProvider,
            PlatformTransactionManager transactionManager) {
        this.bookRepository = bookRepository;
        this.genreRepository = genreRepository;
        this.editionRepository = editionRepository;
        this.externalIdentifierRepository = externalIdentifierRepository;
        this.bookProvider = bookProvider;
        this.readOnlyTransaction = new TransactionTemplate(transactionManager);
        this.readOnlyTransaction.setReadOnly(true);
    }

    /** API-005: catálogo local, opcionalmente filtrado por género local. */
    @Transactional(readOnly = true)
    public PageResponse<BookResponse> listBooks(UUID genreId, Pageable pageable) {
        Page<Book> page = genreId == null
                ? bookRepository.findByStatus(BookStatus.ACTIVE, pageable)
                : bookRepository.findDistinctByStatusAndGenresId(BookStatus.ACTIVE, genreId, pageable);
        return PageResponse.from(page, CatalogService::toBookResponse);
    }

    /** API-006: detalle de un libro ACTIVE. */
    @Transactional(readOnly = true)
    public BookDetailResponse getBook(UUID id) {
        Book book = bookRepository.findById(id)
                .filter(b -> b.getStatus() == BookStatus.ACTIVE)
                .orElseThrow(BookNotFoundException::new);

        List<EditionResponse> editions = editionRepository.findByBookId(id).stream()
                .map(e -> new EditionResponse(e.getId(), e.getIsbn(), e.getPublisher(), e.getLanguage(),
                        e.getPageCount(), e.getCoverUrl(), e.getPublicationDateText()))
                .toList();
        List<ExternalIdentifierResponse> identifiers = externalIdentifierRepository.findByBookId(id).stream()
                .map(i -> new ExternalIdentifierResponse(i.getProvider().name(), i.getExternalId()))
                .toList();

        return new BookDetailResponse(
                book.getId(),
                book.getTitle(),
                book.getSynopsis(),
                book.getOriginalPublicationYear(),
                authors(book),
                genres(book),
                editions,
                identifiers,
                null,
                0);
    }

    /** API-008: géneros activos ordenados por nombre. */
    @Transactional(readOnly = true)
    public List<GenreResponse> listGenres() {
        return genreRepository.findByStatusOrderByNameAsc(GenreStatus.ACTIVE).stream()
                .map(CatalogService::toGenreResponse)
                .toList();
    }

    /**
     * API-007: resultados locales y externos diferenciados con paginación
     * independiente (page y size aplican a ambas secciones). Los resultados
     * externos ya importados se deduplican por provider + external_id,
     * priorizando el registro local. Si Open Library falla, la sección
     * local se devuelve igualmente.
     */
    public BookSearchResponse search(String title, String author, int page, int size) {
        String cleanTitle = clean(title);
        String cleanAuthor = clean(author);
        if (cleanTitle == null && cleanAuthor == null) {
            throw new InvalidRequestException("title or author is required.");
        }
        PageRequests.validate(page, size, PageRequests.MAX_EXTERNAL_SIZE);

        // La llamada externa ocurre fuera de cualquier transacción.
        ExternalSearchPage externalPage = null;
        try {
            externalPage = bookProvider.search(cleanTitle, cleanAuthor, page, size);
        } catch (ExternalProviderUnavailableException e) {
            log.warn("Open Library unavailable during search: {}", e.getMessage());
        }
        ExternalSearchPage external = externalPage;

        return readOnlyTransaction.execute(status -> {
            Page<Book> localPage = bookRepository.searchLocal(
                    BookStatus.ACTIVE,
                    pattern(cleanTitle),
                    cleanAuthor == null,
                    pattern(cleanAuthor),
                    PageRequest.of(page, size, Sort.by("title")));
            PageResponse<BookResponse> local = PageResponse.from(localPage, CatalogService::toBookResponse);
            return new BookSearchResponse(local, externalSection(external, page, size, local));
        });
    }

    private ExternalSearchSection externalSection(
            ExternalSearchPage externalPage, int page, int size, PageResponse<BookResponse> local) {
        if (externalPage == null) {
            return new ExternalSearchSection(false, List.of(), page, size, 0);
        }

        List<String> externalIds = externalPage.items().stream().map(ExternalBook::externalId).toList();
        Map<String, UUID> importedIds = externalIds.isEmpty()
                ? Map.of()
                : externalIdentifierRepository
                        .findByProviderAndExternalIdIn(BookProviderType.OPEN_LIBRARY, externalIds).stream()
                        .collect(Collectors.toMap(BookExternalIdentifier::getExternalId, i -> i.getBook().getId(),
                                (a, b) -> a));
        Set<UUID> localIds = local.content().stream().map(BookResponse::id).collect(Collectors.toSet());

        List<BookSearchResult> results = externalPage.items().stream()
                // Prioriza el registro local: si ya aparece en la sección local, se omite.
                .filter(item -> !localIds.contains(importedIds.get(item.externalId())))
                .map(item -> {
                    UUID bookId = importedIds.get(item.externalId());
                    return new BookSearchResult(
                            bookId,
                            BookProviderType.OPEN_LIBRARY.name(),
                            item.externalId(),
                            item.title(),
                            item.authorNames().stream().map(ExternalAuthorResponse::new).toList(),
                            item.firstPublishYear(),
                            item.coverUrl(),
                            bookId != null);
                })
                .toList();

        return new ExternalSearchSection(true, results, page, size, externalPage.totalElements());
    }

    static BookResponse toBookResponse(Book book) {
        return new BookResponse(book.getId(), book.getTitle(), book.getOriginalPublicationYear(),
                authors(book), genres(book));
    }

    private static List<AuthorResponse> authors(Book book) {
        return sorted(book.getAuthors(), a -> new AuthorResponse(a.getId(), a.getName()), Author::getName);
    }

    private static List<GenreResponse> genres(Book book) {
        return sorted(book.getGenres(), CatalogService::toGenreResponse, Genre::getName);
    }

    private static GenreResponse toGenreResponse(Genre genre) {
        return new GenreResponse(genre.getId(), genre.getName(), genre.getDescription());
    }

    private static <E, T> List<T> sorted(Set<E> items, Function<E, T> mapper, Function<E, String> key) {
        return items.stream().sorted(Comparator.comparing(key)).map(mapper).toList();
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String stripped = value.strip();
        if (stripped.length() > MAX_CRITERIA_LENGTH) {
            throw new InvalidRequestException("Search criteria must not exceed " + MAX_CRITERIA_LENGTH + " characters.");
        }
        return stripped;
    }

    /** Patrón LIKE con comodines del usuario escapados. */
    private static String pattern(String value) {
        if (value == null) {
            return "%";
        }
        String escaped = value.toLowerCase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
