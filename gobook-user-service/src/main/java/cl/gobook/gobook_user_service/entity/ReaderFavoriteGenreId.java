package cl.gobook.gobook_user_service.entity;

import java.io.Serializable;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * Clave compuesta de reader_favorite_genres: PRIMARY KEY(profile_id, genre_id).
 */
@Embeddable
public class ReaderFavoriteGenreId implements Serializable {

    @Column(name = "profile_id", nullable = false)
    private UUID profileId;

    @Column(name = "genre_id", nullable = false)
    private UUID genreId;

    protected ReaderFavoriteGenreId() {
    }

    public ReaderFavoriteGenreId(UUID profileId, UUID genreId) {
        this.profileId = profileId;
        this.genreId = genreId;
    }

    public UUID getProfileId() {
        return profileId;
    }

    public UUID getGenreId() {
        return genreId;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof ReaderFavoriteGenreId that)) {
            return false;
        }
        return Objects.equals(profileId, that.profileId)
                && Objects.equals(genreId, that.genreId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(profileId, genreId);
    }
}
