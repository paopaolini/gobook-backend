package cl.gobook.gobook_reading_service.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_reading_service.entity.LibraryEntry;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;

public interface LibraryEntryRepository extends JpaRepository<LibraryEntry, UUID> {

    /** RF-019: biblioteca personal (userId debe provenir del JWT validado). */
    Page<LibraryEntry> findByUserId(UUID userId, Pageable pageable);

    /** RF-018: libros completados y filtros por estado. */
    Page<LibraryEntry> findByUserIdAndStatus(UUID userId, ReadingStatus status, Pageable pageable);

    Optional<LibraryEntry> findByUserIdAndBookId(UUID userId, UUID bookId);

    boolean existsByUserIdAndBookId(UUID userId, UUID bookId);

    /** EP3: métricas del informe de lectura asíncrono. */
    long countByUserId(UUID userId);

    long countByUserIdAndStatus(UUID userId, ReadingStatus status);
}
