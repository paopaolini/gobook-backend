package cl.gobook.gobook_reading_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateLibraryEntryRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateReviewRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.UpdateReviewRequest;
import cl.gobook.gobook_reading_service.entity.LibraryEntry;
import cl.gobook.gobook_reading_service.entity.Review;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;
import cl.gobook.gobook_reading_service.repository.LibraryEntryRepository;
import cl.gobook.gobook_reading_service.repository.ReviewRepository;

/** Reglas de negocio de biblioteca y reseñas (sin base de datos). */
class ReadingServiceUnitTests {

    private LibraryEntryRepository libraryRepository;
    private ReviewRepository reviewRepository;
    private ReadingService service;
    private final UUID owner = UUID.randomUUID();
    private final UUID other = UUID.randomUUID();
    private final UUID bookId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        libraryRepository = mock(LibraryEntryRepository.class);
        reviewRepository = mock(ReviewRepository.class);
        service = new ReadingService(libraryRepository, reviewRepository);
        when(libraryRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(reviewRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static HttpStatus statusOf(Throwable e) {
        return ((ApiException) e).status();
    }

    @Test
    void duplicateLibraryEntryIsConflict() {
        when(libraryRepository.existsByUserIdAndBookId(owner, bookId)).thenReturn(true);
        assertThatThrownBy(() -> service.addEntry(owner, bookId, ReadingStatus.WANT_TO_READ))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void editionIdOtherThanNullIsRejected() {
        assertThatThrownBy(() -> service.validateNewEntry(
                new CreateLibraryEntryRequest(bookId, UUID.randomUUID(), "READING")))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThat(service.validateNewEntry(new CreateLibraryEntryRequest(bookId, null, null)))
                .isEqualTo(ReadingStatus.WANT_TO_READ);
    }

    @Test
    void completedAtIsManagedByServer() {
        LibraryEntry entry = new LibraryEntry(owner, bookId, null, ReadingStatus.READING);
        UUID entryId = UUID.randomUUID();
        when(libraryRepository.findById(entryId)).thenReturn(Optional.of(entry));

        assertThat(service.updateStatus(owner, entryId, "COMPLETED").completedAt()).isNotNull();
        assertThat(service.updateStatus(owner, entryId, "reading").completedAt()).isNull();
    }

    @Test
    void foreignLibraryEntryLooksNotFound() {
        UUID entryId = UUID.randomUUID();
        when(libraryRepository.findById(entryId))
                .thenReturn(Optional.of(new LibraryEntry(other, bookId, null, ReadingStatus.READING)));
        assertThatThrownBy(() -> service.updateStatus(owner, entryId, "COMPLETED"))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void invalidStatusIsBadRequest() {
        assertThatThrownBy(() -> service.updateStatus(owner, UUID.randomUUID(), "FINISHED"))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void reviewValidationAndDuplicate() {
        assertThatThrownBy(() -> service.createReview(owner, bookId, new CreateReviewRequest("ok", 6)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> service.createReview(owner, bookId, new CreateReviewRequest("  ", 3)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));

        when(reviewRepository.existsByUserIdAndBookId(owner, bookId)).thenReturn(true);
        assertThatThrownBy(() -> service.createReview(owner, bookId, new CreateReviewRequest("Bueno", 4)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void onlyOwnerCanEditOrDeleteReview() {
        UUID reviewId = UUID.randomUUID();
        Review foreign = new Review(other, bookId, "Ajena", (short) 3);
        when(reviewRepository.findById(reviewId)).thenReturn(Optional.of(foreign));

        assertThatThrownBy(() -> service.updateReview(owner, reviewId, new UpdateReviewRequest("x", 1)))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        assertThatThrownBy(() -> service.deleteReview(owner, reviewId))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.NOT_FOUND));
        verify(reviewRepository, never()).delete(any());
    }

    @Test
    void ownerEditKeepsAuthorAndBook() {
        UUID reviewId = UUID.randomUUID();
        when(reviewRepository.findById(reviewId)).thenReturn(Optional.of(new Review(owner, bookId, "Antes", (short) 2)));

        var response = service.updateReview(owner, reviewId, new UpdateReviewRequest(null, 5));
        assertThat(response.rating()).isEqualTo(5);
        assertThat(response.content()).isEqualTo("Antes");
        assertThat(response.userId()).isEqualTo(owner);
        assertThat(response.bookId()).isEqualTo(bookId);
        assertThat(response.mine()).isTrue();
    }

    @Test
    void ratingDistinguishesNoReviews() {
        when(reviewRepository.countByBookId(bookId)).thenReturn(0L);
        var empty = service.rating(bookId);
        assertThat(empty.reviewCount()).isZero();
        assertThat(empty.averageRating()).isNull();

        when(reviewRepository.countByBookId(bookId)).thenReturn(3L);
        when(reviewRepository.findAverageRatingByBookId(bookId)).thenReturn(4.333);
        assertThat(service.rating(bookId).averageRating()).isEqualTo(4.3);
    }

    @Test
    void unsupportedSortIsRejected() {
        assertThatThrownBy(() -> ReadingService.pageable(0, 20, "userId", "createdAt"))
                .satisfies(e -> assertThat(statusOf(e)).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> ReadingService.pageable(0, 101, null, "createdAt"))
                .isInstanceOf(ApiException.class);
    }
}
