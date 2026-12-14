package cl.gobook.gobook_catalog_service.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_catalog_service.entity.Edition;
import cl.gobook.gobook_catalog_service.enums.BookProviderType;

public interface EditionRepository extends JpaRepository<Edition, UUID> {

    List<Edition> findByBookId(UUID bookId);

    Optional<Edition> findByProviderAndExternalId(BookProviderType provider, String externalId);
}
