package cl.gobook.gobook_reading_service.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult;
import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult.Outcome;
import cl.gobook.gobook_reading_service.dto.ReportDtos.ReportResponse;
import cl.gobook.gobook_reading_service.dto.ReportDtos.ReportTicket;
import cl.gobook.gobook_reading_service.entity.ReadingReport;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;
import cl.gobook.gobook_reading_service.enums.ReportStatus;
import cl.gobook.gobook_reading_service.repository.LibraryEntryRepository;
import cl.gobook.gobook_reading_service.repository.ReadingReportRepository;
import cl.gobook.gobook_reading_service.repository.ReviewRepository;

/**
 * Lógica de negocio de los informes de lectura (EP3). No conoce RabbitMQ:
 * la publicación y el consumo están en el paquete messaging.
 *
 * - El userId proviene siempre del JWT validado (User Service); los informes
 *   ajenos se responden como 404.
 * - Un usuario no puede tener dos informes no terminales a la vez.
 * - La generación es idempotente: bloqueo de fila y estados terminales.
 */
@Service
public class ReportService {

    static final Set<ReportStatus> IN_PROGRESS = EnumSet.of(ReportStatus.PENDING, ReportStatus.PUBLISH_FAILED);

    private final ReadingReportRepository reportRepository;
    private final LibraryEntryRepository libraryRepository;
    private final ReviewRepository reviewRepository;

    public ReportService(ReadingReportRepository reportRepository, LibraryEntryRepository libraryRepository,
            ReviewRepository reviewRepository) {
        this.reportRepository = reportRepository;
        this.libraryRepository = libraryRepository;
        this.reviewRepository = reviewRepository;
    }

    @Transactional
    public ReportTicket requestReport(UUID userId) {
        if (reportRepository.existsByUserIdAndStatusIn(userId, IN_PROGRESS)) {
            throw new ApiException(HttpStatus.CONFLICT, "REPORT_IN_PROGRESS",
                    "A report is already in progress; wait for it or retry the failed publication.");
        }
        ReadingReport report = reportRepository.saveAndFlush(new ReadingReport(userId));
        return new ReportTicket(report.getId(), report.getEventId());
    }

    /** Reintento manual de una publicación fallida: conserva el mismo eventId. */
    @Transactional
    public ReportTicket prepareRetry(UUID userId, UUID reportId) {
        ReadingReport report = ownReport(userId, reportId);
        if (report.getStatus() != ReportStatus.PUBLISH_FAILED) {
            throw new ApiException(HttpStatus.CONFLICT, "REPORT_NOT_RETRYABLE",
                    "Only reports with status PUBLISH_FAILED can be retried.");
        }
        report.setStatus(ReportStatus.PENDING);
        reportRepository.saveAndFlush(report);
        return new ReportTicket(report.getId(), report.getEventId());
    }

    /** Fallo de publicación visible (nunca PENDING permanente sin recuperación). */
    @Transactional
    public void markPublishFailed(UUID reportId) {
        reportRepository.findForUpdate(reportId)
                .filter(r -> r.getStatus() == ReportStatus.PENDING)
                .ifPresent(r -> {
                    r.setStatus(ReportStatus.PUBLISH_FAILED);
                    reportRepository.saveAndFlush(r);
                });
    }

    @Transactional(readOnly = true)
    public List<ReportResponse> list(UUID userId) {
        return reportRepository.findTop20ByUserIdOrderByRequestedAtDesc(userId).stream()
                .map(ReportResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public ReportResponse get(UUID userId, UUID reportId) {
        return ReportResponse.from(ownReport(userId, reportId));
    }

    /**
     * Genera el informe. El bloqueo de fila serializa entregas duplicadas
     * concurrentes; un informe terminal no se vuelve a procesar.
     */
    @Transactional
    public GenerationResult generate(UUID reportId) {
        Optional<ReadingReport> found = reportRepository.findForUpdate(reportId);
        if (found.isEmpty()) {
            return new GenerationResult(Outcome.NOT_FOUND, reportId, null);
        }
        ReadingReport report = found.get();
        if (report.getStatus().isTerminal()) {
            return new GenerationResult(Outcome.ALREADY_PROCESSED, reportId, report.getUserId());
        }
        UUID userId = report.getUserId();
        Double average = reviewRepository.findAverageRatingByUserId(userId);
        report.complete(
                (int) libraryRepository.countByUserId(userId),
                (int) libraryRepository.countByUserIdAndStatus(userId, ReadingStatus.WANT_TO_READ),
                (int) libraryRepository.countByUserIdAndStatus(userId, ReadingStatus.READING),
                (int) libraryRepository.countByUserIdAndStatus(userId, ReadingStatus.COMPLETED),
                (int) reviewRepository.countByUserId(userId),
                average == null ? null : BigDecimal.valueOf(average).setScale(1, RoundingMode.HALF_UP));
        reportRepository.saveAndFlush(report);
        return new GenerationResult(Outcome.COMPLETED, reportId, userId);
    }

    /** Fallo terminal (DLQ): devuelve el usuario solo si el estado cambió. */
    @Transactional
    public Optional<UUID> markFailed(UUID reportId, String reason) {
        return reportRepository.findForUpdate(reportId)
                .filter(r -> !r.getStatus().isTerminal())
                .map(r -> {
                    r.fail(reason);
                    reportRepository.saveAndFlush(r);
                    return r.getUserId();
                });
    }

    private ReadingReport ownReport(UUID userId, UUID reportId) {
        return reportRepository.findById(reportId)
                .filter(r -> r.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "REPORT_NOT_FOUND", "Report not found."));
    }
}
