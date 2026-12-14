package cl.gobook.gobook_user_service.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Contratos de API-001 a API-004 y de los endpoints internos de User Service. */
public final class UserDtos {

    private UserDtos() {
    }

    /** API-001. */
    public record CreateProfileRequest(String username, String biography) {
    }

    /** API-003: un campo null u omitido no cambia; biography "" la elimina. */
    public record UpdateProfileRequest(String username, String biography) {
    }

    /** API-004: reemplaza la colección completa (vacía elimina las preferencias). */
    public record UpdateFavoriteGenresRequest(List<UUID> genreIds) {
    }

    public record ProfileResponse(
            UUID id,
            String username,
            String biography,
            List<UUID> favoriteGenreIds,
            Instant createdAt,
            Instant updatedAt) {
    }

    /** Interno: identidad del usuario del token (consumido por Reading Service). */
    public record IdentityResponse(UUID userId, String status) {
    }

    /** Interno: nombre de usuario por id interno (consumido por el BFF). */
    public record UsernameResponse(UUID userId, String username) {
    }

    /** Respuesta de API-008 de Catalog (solo se usa el id). */
    public record CatalogGenre(UUID id, String name) {
    }
}
