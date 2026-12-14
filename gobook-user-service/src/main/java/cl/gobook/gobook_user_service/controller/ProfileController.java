package cl.gobook.gobook_user_service.controller;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_user_service.dto.UserDtos.CreateProfileRequest;
import cl.gobook.gobook_user_service.dto.UserDtos.IdentityResponse;
import cl.gobook.gobook_user_service.dto.UserDtos.ProfileResponse;
import cl.gobook.gobook_user_service.dto.UserDtos.UpdateFavoriteGenresRequest;
import cl.gobook.gobook_user_service.dto.UserDtos.UpdateProfileRequest;
import cl.gobook.gobook_user_service.dto.UserDtos.UsernameResponse;
import cl.gobook.gobook_user_service.entity.User;
import cl.gobook.gobook_user_service.service.IdentityService;
import cl.gobook.gobook_user_service.service.ProfileService;

/**
 * API-001 a API-004 (/api/v1/me/**) y endpoints internos (/api/v1/internal/**).
 * La identidad se obtiene solo del JWT validado; el BFF nunca expone /internal.
 */
@RestController
public class ProfileController {

    private final IdentityService identityService;
    private final ProfileService profileService;

    public ProfileController(IdentityService identityService, ProfileService profileService) {
        this.identityService = identityService;
        this.profileService = profileService;
    }

    @PostMapping("/api/v1/me/profile")
    @ResponseStatus(HttpStatus.CREATED)
    public ProfileResponse create(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateProfileRequest request) {
        return profileService.create(identityService.resolveActiveUser(jwt), request);
    }

    @GetMapping("/api/v1/me/profile")
    public ProfileResponse get(@AuthenticationPrincipal Jwt jwt) {
        return profileService.get(identityService.resolveActiveUser(jwt));
    }

    @PatchMapping("/api/v1/me/profile")
    public ProfileResponse update(@AuthenticationPrincipal Jwt jwt, @RequestBody UpdateProfileRequest request) {
        return profileService.update(identityService.resolveActiveUser(jwt), request);
    }

    @PutMapping("/api/v1/me/genres")
    public ProfileResponse replaceGenres(@AuthenticationPrincipal Jwt jwt, @RequestBody UpdateFavoriteGenresRequest request) {
        User user = identityService.resolveActiveUser(jwt);
        Set<UUID> genreIds = profileService.validateGenres(request == null ? null : request.genreIds(), jwt.getTokenValue());
        return profileService.replaceGenres(user, genreIds);
    }

    /** Interno: identidad y estado vigente del usuario del token (sin caché). */
    @GetMapping("/api/v1/internal/identity")
    public IdentityResponse identity(@AuthenticationPrincipal Jwt jwt) {
        User user = identityService.resolveActiveUser(jwt);
        return new IdentityResponse(user.getId(), user.getStatus().name());
    }

    /** Interno: nombres de usuario por lote (máximo 100 ids). */
    @GetMapping("/api/v1/internal/usernames")
    public List<UsernameResponse> usernames(@RequestParam(name = "ids", required = false) List<UUID> ids) {
        return profileService.usernames(ids);
    }
}
