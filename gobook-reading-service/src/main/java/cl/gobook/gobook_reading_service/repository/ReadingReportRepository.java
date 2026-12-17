package cl.gobook.gobook_reading_service.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import cl.gobook.gobook_reading_service.entity.ReadingReport;
import cl.gobook.gobook_reading_service.enums.ReportStatus;

public interface ReadingReportRepository extends JpaRepository<ReadingReport, UUID> {

    List<ReadingReport> findTop20ByUserIdOrderByRequestedAtDesc(UUID userId);

    boolean existsByUserIdAndStatusIn(UUID userId, Collection<ReportStatus> statuses);

    /**
     * Bloqueo de fila (SELECT ... FOR UPDATE): evita que dos consumidores
     * generen el mismo informe a la vez ante entregas duplicadas.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ReadingReport r where r.id = :id")
    Optional<ReadingReport> findForUpdate(@Param("id") UUID id);
}
