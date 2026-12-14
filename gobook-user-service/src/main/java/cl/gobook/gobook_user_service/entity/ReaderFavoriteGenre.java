package cl.gobook.gobook_user_service.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

/**
 * Género favorito de un lector (tabla reader_favorite_genres, migración V3).
 *
 * profile_id es FK física a reader_profiles. genre_id es una referencia
 * LÓGICA a gobook_catalog.genres.id: no existe FK entre bases de datos y
 * su validez debe comprobarse mediante Catalog Service.
 */
@Entity
@Table(name = "reader_favorite_genres")
public class ReaderFavoriteGenre {

    @EmbeddedId
    private ReaderFavoriteGenreId id;

    @MapsId("profileId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "profile_id", nullable = false)
    private ReaderProfile profile;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ReaderFavoriteGenre() {
    }

    public ReaderFavoriteGenre(ReaderProfile profile, UUID genreId) {
        this.profile = profile;
        this.id = new ReaderFavoriteGenreId(profile.getId(), genreId);
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = Instant.now();
    }

    public ReaderFavoriteGenreId getId() {
        return id;
    }

    public ReaderProfile getProfile() {
        return profile;
    }

    public UUID getGenreId() {
        return id.getGenreId();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
