package cl.gobook.gobook_reading_service.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import cl.gobook.gobook_reading_service.enums.ReportStatus;

/**
 * Informe de lectura generado de forma asíncrona (tabla reading_reports, V3).
 * El identificador y el eventId se asignan en la aplicación y son inmutables.
 */
@Entity
@Table(name = "reading_reports")
public class ReadingReport {

    @Id
    private UUID id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private ReportStatus status;

    @Column(name = "total_books")
    private Integer totalBooks;

    @Column(name = "want_to_read_books")
    private Integer wantToReadBooks;

    @Column(name = "reading_books")
    private Integer readingBooks;

    @Column(name = "completed_books")
    private Integer completedBooks;

    @Column(name = "reviews_count")
    private Integer reviewsCount;

    @Column(name = "average_rating", precision = 3, scale = 1)
    private BigDecimal averageRating;

    @Column(name = "failure_reason", length = 200)
    private String failureReason;

    @Column(name = "requested_at", nullable = false, updatable = false)
    private Instant requestedAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    protected ReadingReport() {
    }

    public ReadingReport(UUID userId) {
        this.id = UUID.randomUUID();
        this.eventId = UUID.randomUUID();
        this.userId = userId;
        this.status = ReportStatus.PENDING;
    }

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        this.requestedAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void complete(int total, int wantToRead, int reading, int completed, int reviews, BigDecimal average) {
        this.totalBooks = total;
        this.wantToReadBooks = wantToRead;
        this.readingBooks = reading;
        this.completedBooks = completed;
        this.reviewsCount = reviews;
        this.averageRating = average;
        this.failureReason = null;
        this.status = ReportStatus.COMPLETED;
        this.completedAt = Instant.now();
    }

    public void fail(String reason) {
        this.status = ReportStatus.FAILED;
        this.failureReason = reason == null ? null : reason.substring(0, Math.min(reason.length(), 200));
        this.completedAt = Instant.now();
    }

    public void setStatus(ReportStatus status) {
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getEventId() {
        return eventId;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public Integer getTotalBooks() {
        return totalBooks;
    }

    public Integer getWantToReadBooks() {
        return wantToReadBooks;
    }

    public Integer getReadingBooks() {
        return readingBooks;
    }

    public Integer getCompletedBooks() {
        return completedBooks;
    }

    public Integer getReviewsCount() {
        return reviewsCount;
    }

    public BigDecimal getAverageRating() {
        return averageRating;
    }

    public String getFailureReason() {
        return failureReason;
    }

    public Instant getRequestedAt() {
        return requestedAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }
}
