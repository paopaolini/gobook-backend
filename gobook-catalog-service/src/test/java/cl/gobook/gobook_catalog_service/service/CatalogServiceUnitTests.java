package cl.gobook.gobook_catalog_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookSearchResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookSearchResult;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.entity.BookExternalIdentifier;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;
import cl.gobook.gobook_catalog_service.enums.BookStatus;
import cl.gobook.gobook_catalog_service.provider.BookProvider;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalBook;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalSearchPage;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalWork;
import cl.gobook.gobook_catalog_service.provider.ExternalProviderUnavailableException;
import cl.gobook.gobook_catalog_service.provider.OpenLibraryProperties;
import cl.gobook.gobook_catalog_service.repository.BookExternalIdentifierRepository;
import cl.gobook.gobook_catalog_service.repository.BookRepository;
import cl.gobook.gobook_catalog_service.repository.EditionRepository;
import cl.gobook.gobook_catalog_service.repository.GenreRepository;

/** Reglas de negocio con dobles de prueba (sin base de datos ni Open Library). */
class CatalogServiceUnitTests {

    private static final String WORK = "/works/OL45883W";

    private BookRepository bookRepository;
    private BookExternalIdentifierRepository identifierRepository;
    private BookProvider provider;
    private BookImportWriter writer;
    private CatalogService catalogService;
    private BookImportService importService;

    @BeforeEach
    void setUp() {
        bookRepository = mock(BookRepository.class);
        identifierRepository = mock(BookExternalIdentifierRepository.class);
        provider = mock(BookProvider.class);
        writer = mock(BookImportWriter.class);
        catalogService = new CatalogService(bookRepository, mock(GenreRepository.class), mock(EditionRepository.class),
                identifierRepository, provider, mock(PlatformTransactionManager.class));
        OpenLibraryProperties properties = new OpenLibraryProperties("https://openlibrary.org",
                "https://covers.openlibrary.org", "", Duration.ofSeconds(3), Duration.ofSeconds(4),
                Duration.ofSeconds(8), 5, 200, Duration.ofMinutes(10));
        importService = new BookImportService(identifierRepository, provider, writer, properties);
    }

    private static Book book(String title) {
        Book book = new Book(title, null, null);
        ReflectionTestUtils.setField(book, "id", UUID.randomUUID());
        return book;
    }

    private static BookExternalIdentifier identifier(Book book, String externalId) {
        return new BookExternalIdentifier(book, BookProviderType.OPEN_LIBRARY, externalId);
    }

    private static ExternalBook external(String id) {
        return new ExternalBook(id, "Title " + id, List.of("Author"), null, null);
    }

    // --- API-009: resolución idempotente ---

    @Test
    void resolveReturnsExistingBookWithoutCallingProvider() {
        Book existing = book("Dune");
        when(identifierRepository.findByProviderAndExternalId(BookProviderType.OPEN_LIBRARY, WORK))
                .thenReturn(Optional.of(identifier(existing, WORK)));

        ResolveBookResponse response = importService.resolve("OPEN_LIBRARY", WORK);

        assertThat(response.created()).isFalse();
        assertThat(response.bookId()).isEqualTo(existing.getId());
        verifyNoInteractions(provider, writer);
    }

    @Test
    void resolveImportsNewWork() {
        UUID newId = UUID.randomUUID();
        ExternalWork work = new ExternalWork(WORK, "Dune", null, 1965, List.of("Frank Herbert"));
        when(identifierRepository.findByProviderAndExternalId(any(), any())).thenReturn(Optional.empty());
        when(provider.fetchWork(eq(WORK), any())).thenReturn(work);
        when(writer.importWork(BookProviderType.OPEN_LIBRARY, work)).thenReturn(newId);

        ResolveBookResponse response = importService.resolve("OPEN_LIBRARY", WORK);

        assertThat(response.created()).isTrue();
        assertThat(response.bookId()).isEqualTo(newId);
    }

    @Test
    void concurrentImportReturnsTheWinningRecord() {
        Book winner = book("Dune");
        ExternalWork work = new ExternalWork(WORK, "Dune", null, null, List.of());
        when(identifierRepository.findByProviderAndExternalId(BookProviderType.OPEN_LIBRARY, WORK))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(identifier(winner, WORK)));
        when(provider.fetchWork(eq(WORK), any())).thenReturn(work);
        when(writer.importWork(any(), any())).thenThrow(new DataIntegrityViolationException("uk_book_external_identifiers"));

        ResolveBookResponse response = importService.resolve("OPEN_LIBRARY", WORK);

        assertThat(response.created()).isFalse();
        assertThat(response.bookId()).isEqualTo(winner.getId());
    }

    @Test
    void resolveRejectsInvalidProviderOrIdentifier() {
        assertThatThrownBy(() -> importService.resolve("GOOGLE", WORK)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> importService.resolve("OPEN_LIBRARY", "https://evil.example/works/OL1W"))
                .isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> importService.resolve("OPEN_LIBRARY", "/books/OL1M"))
                .isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(identifierRepository, provider, writer);
    }

    @Test
    void resolvePropagatesProviderFailureWithoutWriting() {
        when(identifierRepository.findByProviderAndExternalId(any(), any())).thenReturn(Optional.empty());
        when(provider.fetchWork(eq(WORK), any())).thenThrow(new ExternalProviderUnavailableException("down"));

        assertThatThrownBy(() -> importService.resolve("OPEN_LIBRARY", WORK))
                .isInstanceOf(ExternalProviderUnavailableException.class);
        verify(writer, never()).importWork(any(), any());
    }

    // --- API-007: búsqueda ---

    @Test
    void searchKeepsLocalResultsWhenProviderIsUnavailable() {
        Book local = book("Dune");
        when(provider.search(anyString(), any(), anyInt(), anyInt()))
                .thenThrow(new ExternalProviderUnavailableException("down"));
        when(bookRepository.searchLocal(eq(BookStatus.ACTIVE), anyString(), anyBoolean(), anyString(), any()))
                .thenReturn(new PageImpl<>(List.of(local), PageRequest.of(0, 10), 1));

        BookSearchResponse response = catalogService.search("Dune", null, 0, 10);

        assertThat(response.local().content()).hasSize(1);
        assertThat(response.external().available()).isFalse();
        assertThat(response.external().content()).isEmpty();
    }

    @Test
    void searchDeduplicatesByProviderAndExternalIdPrioritizingLocal() {
        Book shownLocally = book("Dune");
        Book importedElsewhere = book("Dune Messiah");
        when(bookRepository.searchLocal(eq(BookStatus.ACTIVE), anyString(), anyBoolean(), anyString(), any()))
                .thenReturn(new PageImpl<>(List.of(shownLocally), PageRequest.of(0, 10), 1));
        when(provider.search(anyString(), any(), anyInt(), anyInt())).thenReturn(new ExternalSearchPage(
                List.of(external("/works/OL1W"), external("/works/OL2W"), external("/works/OL3W")), 3));
        when(identifierRepository.findByProviderAndExternalIdIn(eq(BookProviderType.OPEN_LIBRARY), any()))
                .thenReturn(List.of(identifier(shownLocally, "/works/OL1W"), identifier(importedElsewhere, "/works/OL2W")));

        BookSearchResponse response = catalogService.search("Dune", null, 0, 10);

        assertThat(response.external().available()).isTrue();
        assertThat(response.external().content()).extracting(BookSearchResult::externalId)
                .containsExactly("/works/OL2W", "/works/OL3W");
        BookSearchResult imported = response.external().content().get(0);
        assertThat(imported.imported()).isTrue();
        assertThat(imported.bookId()).isEqualTo(importedElsewhere.getId());
        assertThat(response.external().content().get(1).imported()).isFalse();
        assertThat(response.external().content().get(1).bookId()).isNull();
    }

    @Test
    void searchRequiresCriteriaAndValidPagination() {
        assertThatThrownBy(() -> catalogService.search(" ", null, 0, 10)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> catalogService.search("Dune", null, -1, 10)).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> catalogService.search("Dune", null, 0, 21)).isInstanceOf(InvalidRequestException.class);
        verifyNoInteractions(provider);
    }

    @Test
    void inactiveBookIsNotReturnedToReaders() {
        Book inactive = book("Hidden");
        inactive.setStatus(BookStatus.INACTIVE);
        when(bookRepository.findById(inactive.getId())).thenReturn(Optional.of(inactive));

        assertThatThrownBy(() -> catalogService.getBook(inactive.getId())).isInstanceOf(BookNotFoundException.class);
    }

    @Test
    void sortIsRestrictedToAllowedProperties() {
        assertThat(PageRequests.of(0, 20, "createdAt,desc").getSort().toString()).isEqualTo("createdAt: DESC");
        assertThatThrownBy(() -> PageRequests.of(0, 20, "password")).isInstanceOf(InvalidRequestException.class);
        assertThatThrownBy(() -> PageRequests.of(0, 101, null)).isInstanceOf(InvalidRequestException.class);
    }
}
