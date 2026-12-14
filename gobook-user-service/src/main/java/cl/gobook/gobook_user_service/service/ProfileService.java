package cl.gobook.gobook_user_service.service;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.gobook.gobook_user_service.client.InternalServiceClient;
import cl.gobook.gobook_user_service.dto.UserDtos.CatalogGenre;
import cl.gobook.gobook_user_service.dto.UserDtos.CreateProfileRequest;
import cl.gobook.gobook_user_service.dto.UserDtos.ProfileResponse;
import cl.gobook.gobook_user_service.dto.UserDtos.UpdateProfileRequest;
import cl.gobook.gobook_user_service.dto.UserDtos.UsernameResponse;
import cl.gobook.gobook_user_service.entity.ReaderFavoriteGenre;
import cl.gobook.gobook_user_service.entity.ReaderProfile;
import cl.gobook.gobook_user_service.entity.User;
import cl.gobook.gobook_user_service.repository.ReaderFavoriteGenreRepository;
import cl.gobook.gobook_user_service.repository.ReaderProfileRepository;

/** Perfil propio y géneros favoritos (API-001 a API-004). */
@Service
public class ProfileService {

    static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_.]{3,50}$");
    static final int MAX_BIOGRAPHY = 1000;
    static final int MAX_FAVORITE_GENRES = 10;
    static final int MAX_USERNAME_LOOKUP = 100;

    private final ReaderProfileRepository profileRepository;
    private final ReaderFavoriteGenreRepository favoriteRepository;
    private final InternalServiceClient catalogClient;

    public ProfileService(
            ReaderProfileRepository profileRepository,
            ReaderFavoriteGenreRepository favoriteRepository,
            InternalServiceClient catalogClient) {
        this.profileRepository = profileRepository;
        this.favoriteRepository = favoriteRepository;
        this.catalogClient = catalogClient;
    }

    @Transactional
    public ProfileResponse create(User user, CreateProfileRequest request) {
        if (profileRepository.findByUserId(user.getId()).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, "PROFILE_ALREADY_EXISTS", "The profile already exists.");
        }
        String username = validUsername(request == null ? null : request.username());
        ensureUsernameAvailable(username);
        ReaderProfile profile = profileRepository.saveAndFlush(
                new ReaderProfile(user, username, normalizeBiography(request.biography())));
        return toResponse(profile, List.of());
    }

    @Transactional(readOnly = true)
    public ProfileResponse get(User user) {
        ReaderProfile profile = requireProfile(user);
        return toResponse(profile, genreIds(profile));
    }

    @Transactional
    public ProfileResponse update(User user, UpdateProfileRequest request) {
        ReaderProfile profile = requireProfile(user);
        if (request != null && request.username() != null) {
            String username = validUsername(request.username());
            if (!username.equals(profile.getUsername())) {
                ensureUsernameAvailable(username);
                profile.setUsername(username);
            }
        }
        if (request != null && request.biography() != null) {
            profile.setBiography(normalizeBiography(request.biography()));
        }
        profileRepository.saveAndFlush(profile);
        return toResponse(profile, genreIds(profile));
    }

    /** Valida los géneros contra Catalog (con el token del usuario) antes de abrir la transacción. */
    public Set<UUID> validateGenres(List<UUID> genreIds, String accessToken) {
        if (genreIds == null) {
            throw ApiException.badRequest("genreIds is required.");
        }
        Set<UUID> requested = new LinkedHashSet<>(genreIds);
        if (requested.contains(null)) {
            throw ApiException.badRequest("genreIds must not contain null values.");
        }
        if (requested.size() > MAX_FAVORITE_GENRES) {
            throw ApiException.badRequest("A maximum of " + MAX_FAVORITE_GENRES + " favorite genres is allowed.");
        }
        if (requested.isEmpty()) {
            return requested;
        }
        List<CatalogGenre> active = catalogClient.get("/api/v1/genres", Map.of(),
                new ParameterizedTypeReference<List<CatalogGenre>>() { }, accessToken);
        Set<UUID> activeIds = active == null ? Set.of()
                : active.stream().map(CatalogGenre::id).collect(Collectors.toSet());
        if (!activeIds.containsAll(requested)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "GENRE_NOT_FOUND", "One or more genres do not exist.");
        }
        return requested;
    }

    @Transactional
    public ProfileResponse replaceGenres(User user, Set<UUID> genreIds) {
        ReaderProfile profile = requireProfile(user);
        favoriteRepository.deleteAll(favoriteRepository.findByIdProfileId(profile.getId()));
        favoriteRepository.flush();
        favoriteRepository.saveAll(genreIds.stream().map(id -> new ReaderFavoriteGenre(profile, id)).toList());
        return toResponse(profile, List.copyOf(genreIds));
    }

    @Transactional(readOnly = true)
    public List<UsernameResponse> usernames(Collection<UUID> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        if (userIds.size() > MAX_USERNAME_LOOKUP) {
            throw ApiException.badRequest("A maximum of " + MAX_USERNAME_LOOKUP + " ids is allowed.");
        }
        return profileRepository.findByUserIdIn(userIds).stream()
                .map(p -> new UsernameResponse(p.getUser().getId(), p.getUsername()))
                .toList();
    }

    private ReaderProfile requireProfile(User user) {
        return profileRepository.findByUserId(user.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "PROFILE_NOT_FOUND", "Profile not found."));
    }

    private void ensureUsernameAvailable(String username) {
        if (profileRepository.existsByUsername(username)) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_ALREADY_EXISTS", "The username is already in use.");
        }
    }

    private static String validUsername(String username) {
        String value = username == null ? "" : username.strip();
        if (!USERNAME.matcher(value).matches()) {
            throw ApiException.badRequest("username must have 3 to 50 characters: letters, digits, '_' or '.'.");
        }
        return value;
    }

    private static String normalizeBiography(String biography) {
        if (biography == null || biography.isBlank()) {
            return null;
        }
        String value = biography.strip();
        if (value.length() > MAX_BIOGRAPHY) {
            throw ApiException.badRequest("biography must not exceed " + MAX_BIOGRAPHY + " characters.");
        }
        return value;
    }

    private List<UUID> genreIds(ReaderProfile profile) {
        return favoriteRepository.findByIdProfileId(profile.getId()).stream()
                .map(ReaderFavoriteGenre::getGenreId).toList();
    }

    private static ProfileResponse toResponse(ReaderProfile profile, List<UUID> genreIds) {
        return new ProfileResponse(profile.getId(), profile.getUsername(), profile.getBiography(), genreIds,
                profile.getCreatedAt(), profile.getUpdatedAt());
    }
}
