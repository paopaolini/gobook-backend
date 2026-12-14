package cl.gobook.gobook_catalog_service.service;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;
import cl.gobook.gobook_catalog_service.provider.BookProvider;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalWork;
import cl.gobook.gobook_catalog_service.provider.OpenLibraryAdapter;
import cl.gobook.gobook_catalog_service.provider.OpenLibraryProperties;
import cl.gobook.gobook_catalog_service.repository.BookExternalIdentifierRepository;

/**
 * API-009: resolución idempotente de una obra externa.
 *
 * 1. Valida proveedor y formato del identificador (nunca URLs arbitrarias).
 * 2. Si ya existe localmente, devuelve el recurso existente (created=false).
 * 3. Si no, consulta Open Library FUERA de toda transacción, dentro de un
 *    presupuesto de tiempo total, e importa en una transacción local.
 * 4. Ante una importación concurrente de la misma obra, la restricción
 *    UNIQUE(provider, external_id) rechaza la segunda inserción, que se
 *    revierte por completo; se relee y devuelve el registro ganador.
 */
@Service
public class BookImportService {

    private final BookExternalIdentifierRepository externalIdentifierRepository;
    private final BookProvider bookProvider;
    private final BookImportWriter writer;
    private final OpenLibraryProperties properties;

    public BookImportService(
            BookExternalIdentifierRepository externalIdentifierRepository,
            BookProvider bookProvider,
            BookImportWriter writer,
            OpenLibraryProperties properties) {
        this.externalIdentifierRepository = externalIdentifierRepository;
        this.bookProvider = bookProvider;
        this.writer = writer;
        this.properties = properties;
    }

    public ResolveBookResponse resolve(String providerName, String externalId) {
        BookProviderType provider = parseProvider(providerName);
        String id = externalId == null ? "" : externalId.strip();
        if (!OpenLibraryAdapter.WORK_ID.matcher(id).matches()) {
            throw new InvalidRequestException("externalId must be an Open Library work identifier such as /works/OL45883W.");
        }

        Optional<UUID> existing = findExisting(provider, id);
        if (existing.isPresent()) {
            return new ResolveBookResponse(existing.get(), provider.name(), id, false);
        }

        Instant deadline = Instant.now().plus(properties.operationBudget());
        ExternalWork work = bookProvider.fetchWork(id, deadline);

        try {
            UUID bookId = writer.importWork(provider, work);
            return new ResolveBookResponse(bookId, provider.name(), id, true);
        } catch (DataIntegrityViolationException e) {
            UUID bookId = findExisting(provider, id).orElseThrow(() -> e);
            return new ResolveBookResponse(bookId, provider.name(), id, false);
        }
    }

    private Optional<UUID> findExisting(BookProviderType provider, String id) {
        return externalIdentifierRepository.findByProviderAndExternalId(provider, id)
                .map(identifier -> identifier.getBook().getId());
    }

    private static BookProviderType parseProvider(String providerName) {
        if (BookProviderType.OPEN_LIBRARY.name().equals(providerName == null ? null : providerName.strip())) {
            return BookProviderType.OPEN_LIBRARY;
        }
        throw new InvalidRequestException("provider must be OPEN_LIBRARY.");
    }
}
