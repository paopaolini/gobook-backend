package cl.gobook.gobook_catalog_service.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import cl.gobook.gobook_catalog_service.enums.BookProviderType;

/**
 * Edición específica de una obra (tabla editions, migración V7).
 *
 * provider y external_id son opcionales pero se informan juntos.
 * La fecha de publicación externa se conserva como texto para no
 * inventar fechas completas. La portada es solo una URL externa.
 */
@Entity
@Table(name = "editions")
public class Edition {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", length = 20)
    private BookProviderType provider;

    @Column(name = "external_id", length = 255)
    private String externalId;

    @Column(name = "isbn", length = 20)
    private String isbn;

    @Column(name = "publisher", length = 255)
    private String publisher;

    @Column(name = "language", length = 20)
    private String language;

    @Column(name = "page_count")
    private Integer pageCount;

    @Column(name = "cover_url", columnDefinition = "text")
    private String coverUrl;

    @Column(name = "publication_date_text", length = 50)
    private String publicationDateText;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Edition() {
    }

    public Edition(Book book, BookProviderType provider, String externalId) {
        this.book = book;
        this.provider = provider;
        this.externalId = externalId;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public Book getBook() {
        return book;
    }

    public BookProviderType getProvider() {
        return provider;
    }

    public String getExternalId() {
        return externalId;
    }

    public String getIsbn() {
        return isbn;
    }

    public void setIsbn(String isbn) {
        this.isbn = isbn;
    }

    public String getPublisher() {
        return publisher;
    }

    public void setPublisher(String publisher) {
        this.publisher = publisher;
    }

    public String getLanguage() {
        return language;
    }

    public void setLanguage(String language) {
        this.language = language;
    }

    public Integer getPageCount() {
        return pageCount;
    }

    public void setPageCount(Integer pageCount) {
        this.pageCount = pageCount;
    }

    public String getCoverUrl() {
        return coverUrl;
    }

    public void setCoverUrl(String coverUrl) {
        this.coverUrl = coverUrl;
    }

    public String getPublicationDateText() {
        return publicationDateText;
    }

    public void setPublicationDateText(String publicationDateText) {
        this.publicationDateText = publicationDateText;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
