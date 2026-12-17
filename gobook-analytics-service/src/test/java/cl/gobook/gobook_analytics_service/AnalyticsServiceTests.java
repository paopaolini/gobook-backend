package cl.gobook.gobook_analytics_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;

import cl.gobook.gobook_analytics_service.dto.ReadingEvent;
import cl.gobook.gobook_analytics_service.dto.ReviewEvent;
import cl.gobook.gobook_analytics_service.service.AnalyticsService;
import cl.gobook.gobook_analytics_service.service.InvalidEventException;

/** Agregaciones, validación de DTO e idempotencia (sin Kafka). */
class AnalyticsServiceTests {

    private final AnalyticsService service = new AnalyticsService(
            Validation.buildDefaultValidatorFactory().getValidator());

    private static ReviewEvent review(String type, UUID reviewId, UUID bookId, int rating) {
        return new ReviewEvent(UUID.randomUUID(), type, reviewId, UUID.randomUUID(), bookId, rating, Instant.now());
    }

    @Test
    void readingEventsAreCountedOncePerEventId() {
        ReadingEvent event = new ReadingEvent(UUID.randomUUID(), "READING_STATUS_CHANGED", UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), "COMPLETED", Instant.now());
        assertThat(service.recordReading(event)).isEqualTo(AnalyticsService.Result.APPLIED);
        assertThat(service.recordReading(event)).isEqualTo(AnalyticsService.Result.DUPLICATE);
        assertThat(service.eventsOfType("READING_STATUS_CHANGED")).isEqualTo(1);
        assertThat(service.libraryStatusChanges("COMPLETED")).isEqualTo(1);
    }

    @Test
    void averageRatingFollowsCreateUpdateAndDelete() {
        UUID book = UUID.randomUUID();
        UUID r1 = UUID.randomUUID();
        UUID r2 = UUID.randomUUID();
        service.recordReview(review("REVIEW_CREATED", r1, book, 5));
        service.recordReview(review("REVIEW_CREATED", r2, book, 3));
        assertThat(service.averageRating(book)).isEqualTo(4.0);
        service.recordReview(review("REVIEW_UPDATED", r2, book, 1));
        assertThat(service.averageRating(book)).isEqualTo(3.0);
        service.recordReview(review("REVIEW_DELETED", r1, book, 5));
        assertThat(service.averageRating(book)).isEqualTo(1.0);
    }

    @Test
    void invalidEventsAreRejected() {
        assertThatThrownBy(() -> service.recordReview(review("REVIEW_CREATED", UUID.randomUUID(), UUID.randomUUID(), 9)))
                .isInstanceOf(InvalidEventException.class).hasMessageContaining("rating");
        assertThatThrownBy(() -> service.recordReading(new ReadingEvent(UUID.randomUUID(), "UNKNOWN",
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "READING", Instant.now())))
                .isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> service.recordReading(null)).isInstanceOf(InvalidEventException.class);
    }
}
