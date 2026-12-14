package cl.gobook.gobook_user_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;

import cl.gobook.gobook_user_service.client.InternalServiceClient;
import cl.gobook.gobook_user_service.dto.UserDtos.CatalogGenre;
import cl.gobook.gobook_user_service.dto.UserDtos.CreateProfileRequest;
import cl.gobook.gobook_user_service.entity.ReaderProfile;
import cl.gobook.gobook_user_service.entity.User;
import cl.gobook.gobook_user_service.enums.UserStatus;
import cl.gobook.gobook_user_service.repository.ReaderFavoriteGenreRepository;
import cl.gobook.gobook_user_service.repository.ReaderProfileRepository;
import cl.gobook.gobook_user_service.repository.UserRepository;

/** Identidad desde el JWT y reglas de perfil (sin base de datos). */
class ProfileServiceUnitTests {

    private static final String ISSUER = "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_test";

    private UserRepository userRepository;
    private ReaderProfileRepository profileRepository;
    private InternalServiceClient catalogClient;
    private IdentityService identityService;
    private ProfileService profileService;

    @BeforeEach
    void setUp() {
        userRepository = mock(UserRepository.class);
        profileRepository = mock(ReaderProfileRepository.class);
        catalogClient = mock(InternalServiceClient.class);
        identityService = new IdentityService(userRepository);
        profileService = new ProfileService(profileRepository, mock(ReaderFavoriteGenreRepository.class), catalogClient);
        when(userRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        when(profileRepository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static Jwt jwt(String subject) {
        return Jwt.withTokenValue("test-token").header("alg", "none")
                .issuer(ISSUER).subject(subject).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                .build();
    }

    @Test
    void newIdentityIsCreatedFromIssuerAndSubjectWithNullEmail() {
        when(userRepository.findByIdentityIssuerAndExternalSubject(ISSUER, "sub-1")).thenReturn(Optional.empty());

        User user = identityService.resolveActiveUser(jwt("sub-1"));

        assertThat(user.getExternalSubject()).isEqualTo("sub-1");
        assertThat(user.getIdentityIssuer()).isEqualTo(ISSUER);
        assertThat(user.getEmail()).isNull();
    }

    @Test
    void suspendedUserIsForbidden() {
        User suspended = new User("sub-2", ISSUER, null);
        suspended.setStatus(UserStatus.SUSPENDED);
        when(userRepository.findByIdentityIssuerAndExternalSubject(ISSUER, "sub-2")).thenReturn(Optional.of(suspended));

        assertThatThrownBy(() -> identityService.resolveActiveUser(jwt("sub-2")))
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void invalidOrTakenUsernameIsRejected() {
        User user = new User("sub-3", ISSUER, null);
        when(profileRepository.findByUserId(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> profileService.create(user, new CreateProfileRequest("a b", null)))
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.BAD_REQUEST));

        when(profileRepository.existsByUsername("lector_1")).thenReturn(true);
        assertThatThrownBy(() -> profileService.create(user, new CreateProfileRequest("lector_1", null)))
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo("USERNAME_ALREADY_EXISTS"));
    }

    @Test
    void secondProfileIsConflict() {
        User user = new User("sub-4", ISSUER, null);
        when(profileRepository.findByUserId(any())).thenReturn(Optional.of(new ReaderProfile(user, "ya_existe", null)));

        assertThatThrownBy(() -> profileService.create(user, new CreateProfileRequest("otro", null)))
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo("PROFILE_ALREADY_EXISTS"));
    }

    @Test
    void favoriteGenresAreValidatedAgainstCatalog() {
        UUID known = UUID.randomUUID();
        when(catalogClient.get(eq("/api/v1/genres"), anyMap(), any(), eq("tok")))
                .thenReturn(List.of(new CatalogGenre(known, "Ficción")));

        assertThat(profileService.validateGenres(List.of(known, known), "tok")).containsExactly(known);
        assertThatThrownBy(() -> profileService.validateGenres(List.of(UUID.randomUUID()), "tok"))
                .satisfies(e -> assertThat(((ApiException) e).code()).isEqualTo("GENRE_NOT_FOUND"));
    }

    @Test
    void emptyGenresSkipCatalogAndTooManyAreRejected() {
        assertThat(profileService.validateGenres(List.of(), "tok")).isEmpty();
        verifyNoInteractions(catalogClient);

        List<UUID> eleven = java.util.stream.Stream.generate(UUID::randomUUID).limit(11).toList();
        assertThatThrownBy(() -> profileService.validateGenres(eleven, "tok"))
                .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void internalClientRejectsForeignDestinations() {
        InternalServiceClient client = InternalServiceClient.create("http://localhost:8082",
                java.time.Duration.ofSeconds(1), java.time.Duration.ofSeconds(1));
        assertThatThrownBy(() -> client.get("http://evil.example/api/v1/genres", java.util.Map.of(),
                new org.springframework.core.ParameterizedTypeReference<String>() { }, "tok"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(URI.create("http://localhost:8082").getHost()).isEqualTo("localhost");
    }
}
