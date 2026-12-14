package cl.gobook.gobook_catalog_service.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_catalog_service.entity.BookExternalIdentifier;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;

public interface BookExternalIdentifierRepository extends JpaRepository<BookExternalIdentifier, UUID> {

    /** Evita duplicados al importar desde un proveedor externo. */
    Optional<BookExternalIdentifier> findByProviderAndExternalId(BookProviderType provider, String externalId);

    List<BookExternalIdentifier> findByBookId(UUID bookId);

    /** API-007: detecta resultados externos ya importados (deduplicación). */
    List<BookExternalIdentifier> findByProviderAndExternalIdIn(BookProviderType provider, Collection<String> externalIds);
}
