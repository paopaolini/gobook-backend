package cl.gobook.gobook_reading_service.service;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateLibraryEntryRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateReviewRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.LibraryEntryResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.PageResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.RatingSummaryResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.ReviewResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.UpdateReviewRequest;
import cl.gobook.gobook_reading_service.entity.LibraryEntry;
import cl.gobook.gobook_reading_service.entity.Review;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.LibraryChange;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.LibraryEntryChanged;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.ReviewChange;
import cl.gobook.gobook_reading_service.events.ReadingDomainEvents.ReviewChanged;
import cl.gobook.gobook_reading_service.repository.LibraryEntryRepository;
import cl.gobook.gobook_reading_service.repository.ReviewRepository;

/**
 * Lógica de biblioteca personal y reseñas (API-010 a API-016).
 * Recibe siempre el userId ya resuelto desde el JWT por User Service;
 * nunca un identificador proporcionado por el cliente. Los recursos ajenos
 * se responden como 404 (D9), incluso para ADMIN actuando como lector.
 */
@Service
public class ReadingService {

    static final int MAX_REVIEW_CONTENT = 2000;
    private static final Set<String> SORTS = Set.of("addedAt", "updatedAt", "createdAt");

    private final LibraryEntryRepository libraryRepository;
    private final ReviewRepository reviewRepository;
    private final ApplicationEventPublisher events;

    public ReadingService(LibraryEntryRepository libraryRepository, ReviewRepository reviewRepository) {
        this(libraryRepository, reviewRepository, event -> { });
    }

    /** EP5: los cambios se publican como eventos de dominio (a Kafka solo tras el commit, perfil kafka). */
    @Autowired
    public ReadingService(LibraryEntryRepository libraryRepository, ReviewRepository reviewRepository,
            ApplicationEventPublisher events) {
        this.libraryRepository = libraryRepository;
        this.reviewRepository = reviewRepository;
        this.events = events;
    }

    private void libraryEvent(LibraryChange type, LibraryEntry e) {
        events.publishEvent(new LibraryEntryChanged(type, e.getId(), e.getUserId(), e.getBookId(),
                e.getStatus().name(), Instant.now()));
    }

    private void reviewEvent(ReviewChange type, Review r) {
        events.publishEvent(new ReviewChanged(type, r.getId(), r.getUserId(), r.getBookId(), r.getRating(),
                Instant.now()));
    }

    // ---------- Biblioteca ----------

    @Transactional(readOnly = true)
    public PageResponse<LibraryEntryResponse> library(UUID userId, String status, int page, int size, String sort) {
        Pageable pageable = pageable(page, size, sort, "updatedAt");
        Page<LibraryEntry> result = status == null || status.isBlank()
                ? libraryRepository.findByUserId(userId, pageable)
                : libraryRepository.findByUserIdAndStatus(userId, parseStatus(status), pageable);
        return PageResponse.from(result, ReadingService::toResponse);
    }

    /** Validación sin acceso a datos (antes de consultar a Catalog). */
    public ReadingStatus validateNewEntry(CreateLibraryEntryRequest request) {
        if (request == null || request.bookId() == null) {
            throw ApiException.badRequest("bookId is required.");
        }
        if (request.editionId() != null) {
            throw ApiException.badRequest("editionId is not supported yet; send null.");
        }
        return request.status() == null ? ReadingStatus.WANT_TO_READ : parseStatus(request.status());
    }

    @Transactional
    public LibraryEntryResponse addEntry(UUID userId, UUID bookId, ReadingStatus status) {
        if (libraryRepository.existsByUserIdAndBookId(userId, bookId)) {
            throw new ApiException(HttpStatus.CONFLICT, "LIBRARY_ENTRY_ALREADY_EXISTS",
                    "The book is already in the library.");
        }
        LibraryEntry entry = new LibraryEntry(userId, bookId, null, status);
        entry.setCompletedAt(status == ReadingStatus.COMPLETED ? Instant.now() : null);
        LibraryEntry saved = libraryRepository.saveAndFlush(entry);
        libraryEvent(LibraryChange.LIBRARY_ENTRY_ADDED, saved);
        return toResponse(saved);
    }

    /** D5: completedAt se asigna al pasar a COMPLETED y se limpia al salir de ese estado. */
    @Transactional
    public LibraryEntryResponse updateStatus(UUID userId, UUID entryId, String status) {
        ReadingStatus newStatus = parseStatus(status);
        LibraryEntry entry = libraryRepository.findById(entryId)
                .filter(e -> e.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "LIBRARY_ENTRY_NOT_FOUND",
                        "Library entry not found."));
        if (newStatus == ReadingStatus.COMPLETED && entry.getStatus() != ReadingStatus.COMPLETED) {
            entry.setCompletedAt(Instant.now());
        } else if (newStatus != ReadingStatus.COMPLETED) {
            entry.setCompletedAt(null);
        }
        entry.setStatus(newStatus);
        LibraryEntry saved = libraryRepository.saveAndFlush(entry);
        libraryEvent(LibraryChange.READING_STATUS_CHANGED, saved);
        return toResponse(saved);
    }

    // ---------- Reseñas ----------

    @Transactional(readOnly = true)
    public PageResponse<ReviewResponse> reviews(UUID bookId, UUID currentUserId, int page, int size, String sort) {
        Pageable pageable = pageable(page, size, sort, "createdAt");
        return PageResponse.from(reviewRepository.findByBookId(bookId, pageable),
                r -> toResponse(r, currentUserId));
    }

    @Transactional
    public ReviewResponse createReview(UUID userId, UUID bookId, CreateReviewRequest request) {
        if (request == null) {
            throw ApiException.badRequest("Body is required.");
        }
        String content = validContent(request.content());
        short rating = validRating(request.rating());
        if (reviewRepository.existsByUserIdAndBookId(userId, bookId)) {
            throw new ApiException(HttpStatus.CONFLICT, "REVIEW_ALREADY_EXISTS",
                    "The user already reviewed this book.");
        }
        Review saved = reviewRepository.saveAndFlush(new Review(userId, bookId, content, rating));
        reviewEvent(ReviewChange.REVIEW_CREATED, saved);
        return toResponse(saved, userId);
    }

    @Transactional
    public ReviewResponse updateReview(UUID userId, UUID reviewId, UpdateReviewRequest request) {
        Review review = ownReview(userId, reviewId);
        if (request != null && request.content() != null) {
            review.setContent(validContent(request.content()));
        }
        if (request != null && request.rating() != null) {
            review.setRating(validRating(request.rating()));
        }
        Review saved = reviewRepository.saveAndFlush(review);
        reviewEvent(ReviewChange.REVIEW_UPDATED, saved);
        return toResponse(saved, userId);
    }

    /** D7: eliminación física (el esquema no contempla soft delete). */
    @Transactional
    public void deleteReview(UUID userId, UUID reviewId) {
        Review review = ownReview(userId, reviewId);
        reviewRepository.delete(review);
        reviewEvent(ReviewChange.REVIEW_DELETED, review);
    }

    @Transactional(readOnly = true)
    public RatingSummaryResponse rating(UUID bookId) {
        long count = reviewRepository.countByBookId(bookId);
        Double average = count == 0 ? null : reviewRepository.findAverageRatingByBookId(bookId);
        return new RatingSummaryResponse(bookId,
                average == null ? null : Math.round(average * 10.0) / 10.0, count);
    }

    // ---------- Auxiliares ----------

    private Review ownReview(UUID userId, UUID reviewId) {
        return reviewRepository.findById(reviewId)
                .filter(r -> r.getUserId().equals(userId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "REVIEW_NOT_FOUND", "Review not found."));
    }

    static ReadingStatus parseStatus(String status) {
        try {
            return ReadingStatus.valueOf(status == null ? "" : status.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("status must be one of WANT_TO_READ, READING, COMPLETED, PAUSED, ABANDONED.");
        }
    }

    private static String validContent(String content) {
        String value = content == null ? "" : content.strip();
        if (value.isEmpty() || value.length() > MAX_REVIEW_CONTENT) {
            throw ApiException.badRequest("content must have 1 to " + MAX_REVIEW_CONTENT + " characters.");
        }
        return value;
    }

    private static short validRating(Integer rating) {
        if (rating == null || rating < 1 || rating > 5) {
            throw ApiException.badRequest("rating must be between 1 and 5.");
        }
        return rating.shortValue();
    }

    static Pageable pageable(int page, int size, String sort, String defaultProperty) {
        if (page < 0 || size < 1 || size > 100) {
            throw ApiException.badRequest("page must be >= 0 and size between 1 and 100.");
        }
        String property = defaultProperty;
        Sort.Direction direction = Sort.Direction.DESC;
        if (sort != null && !sort.isBlank()) {
            String[] parts = sort.split(",");
            if (!SORTS.contains(parts[0].strip()) || parts.length > 2) {
                throw ApiException.badRequest("Unsupported sort.");
            }
            property = parts[0].strip();
            if (parts.length == 2) {
                try {
                    direction = Sort.Direction.fromString(parts[1].strip());
                } catch (IllegalArgumentException e) {
                    throw ApiException.badRequest("Unsupported sort direction.");
                }
            }
        }
        return PageRequest.of(page, size, Sort.by(direction, property));
    }

    private static LibraryEntryResponse toResponse(LibraryEntry e) {
        return new LibraryEntryResponse(e.getId(), e.getBookId(), e.getEditionId(), e.getStatus().name(),
                e.getAddedAt(), e.getUpdatedAt(), e.getCompletedAt());
    }

    private static ReviewResponse toResponse(Review r, UUID currentUserId) {
        return new ReviewResponse(r.getId(), r.getBookId(), r.getUserId(), r.getContent(), r.getRating(),
                r.getUserId().equals(currentUserId), r.getCreatedAt(), r.getUpdatedAt());
    }
}
