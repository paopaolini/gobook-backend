package cl.gobook.gobook_reading_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult.Outcome;
import cl.gobook.gobook_reading_service.entity.ReadingReport;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;
import cl.gobook.gobook_reading_service.enums.ReportStatus;
import cl.gobook.gobook_reading_service.repository.LibraryEntryRepository;
import cl.gobook.gobook_reading_service.repository.ReadingReportRepository;
import cl.gobook.gobook_reading_service.repository.ReviewRepository;

/** Reglas de negocio de los informes: propiedad, concurrencia e idempotencia. */
class ReportServiceUnitTests {

    private ReadingReportRepository reportRepository;
    private LibraryEntryRepository libraryRepository;
    private ReviewRepository reviewRepository;
    private ReportService service;
    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reportRepository = mock(ReadingReportRepository.class);
        libraryRepository = mock(LibraryEntryRepository.class);
        reviewRepository = mock(ReviewRepository.class);
        service = new ReportService(reportRepository, libraryRepository, reviewRepository);
        when(reportRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    @Test
    void secondReportWhileOneIsInProgressIsRejected() {
        when(reportRepository.existsByUserIdAndStatusIn(userId, ReportService.IN_PROGRESS)).thenReturn(true);
        assertThatThrownBy(() -> service.requestReport(userId))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    void requestCreatesPendingReportWithImmutableEventId() {
        var ticket = service.requestReport(userId);
        assertThat(ticket.reportId()).isNotNull();
        assertThat(ticket.eventId()).isNotNull().isNotEqualTo(ticket.reportId());
    }

    @Test
    void reportOfAnotherUserIsNotFound() {
        ReadingReport foreign = new ReadingReport(UUID.randomUUID());
        when(reportRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));
        assertThatThrownBy(() -> service.get(userId, foreign.getId()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.prepareRetry(userId, foreign.getId()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void onlyPublishFailedReportsCanBeRetriedKeepingEventId() {
        ReadingReport report = new ReadingReport(userId);
        when(reportRepository.findById(report.getId())).thenReturn(Optional.of(report));
        assertThatThrownBy(() -> service.prepareRetry(userId, report.getId()))
                .isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status()).isEqualTo(HttpStatus.CONFLICT));

        report.setStatus(ReportStatus.PUBLISH_FAILED);
        var ticket = service.prepareRetry(userId, report.getId());
        assertThat(ticket.eventId()).isEqualTo(report.getEventId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PENDING);
    }

    @Test
    void generateComputesMetricsAndCompletes() {
        ReadingReport report = new ReadingReport(userId);
        when(reportRepository.findForUpdate(report.getId())).thenReturn(Optional.of(report));
        when(libraryRepository.countByUserId(userId)).thenReturn(5L);
        when(libraryRepository.countByUserIdAndStatus(userId, ReadingStatus.COMPLETED)).thenReturn(2L);
        when(reviewRepository.countByUserId(userId)).thenReturn(3L);
        when(reviewRepository.findAverageRatingByUserId(userId)).thenReturn(4.333);

        var result = service.generate(report.getId());

        assertThat(result.outcome()).isEqualTo(Outcome.COMPLETED);
        assertThat(report.getStatus()).isEqualTo(ReportStatus.COMPLETED);
        assertThat(report.getTotalBooks()).isEqualTo(5);
        assertThat(report.getCompletedBooks()).isEqualTo(2);
        assertThat(report.getAverageRating()).isEqualByComparingTo(new BigDecimal("4.3"));
    }

    @Test
    void terminalReportIsNotProcessedTwice() {
        ReadingReport report = new ReadingReport(userId);
        report.complete(0, 0, 0, 0, 0, null);
        when(reportRepository.findForUpdate(report.getId())).thenReturn(Optional.of(report));

        assertThat(service.generate(report.getId()).outcome()).isEqualTo(Outcome.ALREADY_PROCESSED);
        assertThat(service.markFailed(report.getId(), "late")).isEmpty();
        verify(reportRepository, never()).saveAndFlush(any());
    }

    @Test
    void missingReportIsReportedAsNotFound() {
        UUID id = UUID.randomUUID();
        when(reportRepository.findForUpdate(id)).thenReturn(Optional.empty());
        assertThat(service.generate(id).outcome()).isEqualTo(Outcome.NOT_FOUND);
    }

    @Test
    void publishFailureIsVisible() {
        ReadingReport report = new ReadingReport(userId);
        when(reportRepository.findForUpdate(report.getId())).thenReturn(Optional.of(report));
        service.markPublishFailed(report.getId());
        assertThat(report.getStatus()).isEqualTo(ReportStatus.PUBLISH_FAILED);
    }
}
