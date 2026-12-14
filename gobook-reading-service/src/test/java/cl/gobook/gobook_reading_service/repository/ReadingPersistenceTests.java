package cl.gobook.gobook_reading_service.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import cl.gobook.gobook_reading_service.entity.LibraryEntry;
import cl.gobook.gobook_reading_service.entity.Review;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;

/**
 * Pruebas de persistencia contra el PostgreSQL local (gobook_reading).
 * Flyway aplica V1-V2, Hibernate valida el esquema y cada prueba se revierte.
 * Los UUID de usuario y libro son referencias lógicas aleatorias.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class ReadingPersistenceTests {

    private static final PageRequest PAGE = PageRequest.of(0, 20);

    @Autowired
    private LibraryEntryRepository libraryEntryRepository;

    @Autowired
    private ReviewRepository reviewRepository;

    @Test
    void persistsLibraryEntriesAndFiltersByStatus() {
        UUID userId = UUID.randomUUID();

        LibraryEntry reading = libraryEntryRepository.saveAndFlush(
                new LibraryEntry(userId, UUID.randomUUID(), null, ReadingStatus.READING));
        LibraryEntry completed = new LibraryEntry(userId, UUID.randomUUID(), UUID.randomUUID(), ReadingStatus.COMPLETED);
        completed.setCompletedAt(Instant.now());
        completed = libraryEntryRepository.saveAndFlush(completed);

        assertThat(reading.getAddedAt()).isNotNull();
        assertThat(libraryEntryRepository.findByUserId(userId, PAGE).getTotalElements()).isEqualTo(2);
        assertThat(libraryEntryRepository.findByUserIdAndStatus(userId, ReadingStatus.COMPLETED, PAGE).getContent())
                .extracting(LibraryEntry::getId).containsExactly(completed.getId());
        assertThat(libraryEntryRepository.existsByUserIdAndBookId(userId, reading.getBookId())).isTrue();
    }

    @Test
    void updatesReadingStatus() {
        LibraryEntry entry = libraryEntryRepository.saveAndFlush(
                new LibraryEntry(UUID.randomUUID(), UUID.randomUUID(), null, ReadingStatus.WANT_TO_READ));

        entry.setStatus(ReadingStatus.PAUSED);
        libraryEntryRepository.saveAndFlush(entry);

        assertThat(libraryEntryRepository.findByUserIdAndBookId(entry.getUserId(), entry.getBookId()))
                .map(LibraryEntry::getStatus).contains(ReadingStatus.PAUSED);
    }

    @Test
    void rejectsSameBookTwiceForSameUser() {
        UUID userId = UUID.randomUUID();
        UUID bookId = UUID.randomUUID();
        libraryEntryRepository.saveAndFlush(new LibraryEntry(userId, bookId, null, ReadingStatus.READING));

        assertThatThrownBy(() -> libraryEntryRepository.saveAndFlush(
                new LibraryEntry(userId, bookId, null, ReadingStatus.COMPLETED)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void allowsSameBookForDifferentUsers() {
        UUID bookId = UUID.randomUUID();

        libraryEntryRepository.saveAndFlush(new LibraryEntry(UUID.randomUUID(), bookId, null, ReadingStatus.READING));
        libraryEntryRepository.saveAndFlush(new LibraryEntry(UUID.randomUUID(), bookId, null, ReadingStatus.READING));

        assertThat(libraryEntryRepository.findAll()).filteredOn(e -> e.getBookId().equals(bookId)).hasSize(2);
    }

    @Test
    void persistsReviewsAndComputesAverageRating() {
        UUID bookId = UUID.randomUUID();
        Review review = reviewRepository.saveAndFlush(new Review(UUID.randomUUID(), bookId, "Excelente", (short) 5));
        reviewRepository.saveAndFlush(new Review(UUID.randomUUID(), bookId, "Buena", (short) 4));

        assertThat(review.getCreatedAt()).isNotNull();
        assertThat(reviewRepository.findByBookId(bookId, PAGE).getTotalElements()).isEqualTo(2);
        assertThat(reviewRepository.findByUserIdAndBookId(review.getUserId(), bookId)).isPresent();
        assertThat(reviewRepository.findAverageRatingByBookId(bookId)).isEqualTo(4.5);
        assertThat(reviewRepository.findAverageRatingByBookId(UUID.randomUUID())).isNull();
    }

    @Test
    void acceptsRatingLimits() {
        reviewRepository.saveAndFlush(new Review(UUID.randomUUID(), UUID.randomUUID(), "Min", (short) 1));
        reviewRepository.saveAndFlush(new Review(UUID.randomUUID(), UUID.randomUUID(), "Max", (short) 5));
    }

    @Test
    void rejectsRatingBelowOne() {
        assertThatThrownBy(() -> reviewRepository.saveAndFlush(
                new Review(UUID.randomUUID(), UUID.randomUUID(), "Bad", (short) 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsRatingAboveFive() {
        assertThatThrownBy(() -> reviewRepository.saveAndFlush(
                new Review(UUID.randomUUID(), UUID.randomUUID(), "Bad", (short) 6)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsSecondReviewForSameUserAndBook() {
        UUID userId = UUID.randomUUID();
        UUID bookId = UUID.randomUUID();
        reviewRepository.saveAndFlush(new Review(userId, bookId, "First", (short) 3));

        assertThatThrownBy(() -> reviewRepository.saveAndFlush(new Review(userId, bookId, "Second", (short) 4)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}
