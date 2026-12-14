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
import jakarta.persistence.Table;

import cl.gobook.gobook_catalog_service.enums.BookProviderType;

/**
 * Identificador externo de una obra (tabla book_external_identifiers, V4).
 * UNIQUE(provider, external_id) garantiza la importación idempotente.
 */
@Entity
@Table(name = "book_external_identifiers")
public class BookExternalIdentifier {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "book_id", nullable = false)
    private Book book;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 20)
    private BookProviderType provider;

    @Column(name = "external_id", nullable = false, length = 255)
    private String externalId;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    protected BookExternalIdentifier() {
    }

    public BookExternalIdentifier(Book book, BookProviderType provider, String externalId) {
        this.book = book;
        this.provider = provider;
        this.externalId = externalId;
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

    public Instant getLastSyncedAt() {
        return lastSyncedAt;
    }

    public void setLastSyncedAt(Instant lastSyncedAt) {
        this.lastSyncedAt = lastSyncedAt;
    }
}
