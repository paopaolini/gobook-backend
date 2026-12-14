package cl.gobook.gobook_user_service.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.dao.DataIntegrityViolationException;

import cl.gobook.gobook_user_service.entity.ReaderFavoriteGenre;
import cl.gobook.gobook_user_service.entity.ReaderFavoriteGenreId;
import cl.gobook.gobook_user_service.entity.ReaderProfile;
import cl.gobook.gobook_user_service.entity.User;
import cl.gobook.gobook_user_service.enums.UserStatus;

/**
 * Pruebas de persistencia contra el PostgreSQL local (gobook_users).
 *
 * - Flyway aplica las migraciones y Hibernate valida el esquema (validate).
 * - Cada prueba se ejecuta en una transacción que se revierte al finalizar:
 *   no se conservan datos en la base de desarrollo.
 */
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
class UserPersistenceTests {

    private static final String ISSUER = "https://issuer.test/persistence";

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ReaderProfileRepository profileRepository;

    @Autowired
    private ReaderFavoriteGenreRepository favoriteGenreRepository;

    private static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private User newUser() {
        return userRepository.saveAndFlush(new User(unique("sub"), ISSUER, null));
    }

    @Test
    void persistsUserWithDefaultsAndFindsByExternalIdentity() {
        User user = newUser();

        assertThat(user.getId()).isNotNull();
        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(user.getCreatedAt()).isNotNull();

        assertThat(userRepository.findByIdentityIssuerAndExternalSubject(ISSUER, user.getExternalSubject()))
                .map(User::getId)
                .contains(user.getId());
    }

    @Test
    void rejectsDuplicatedExternalIdentity() {
        User user = newUser();

        assertThatThrownBy(() -> userRepository.saveAndFlush(
                new User(user.getExternalSubject(), ISSUER, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void persistsProfileAndFindsByUserAndUsername() {
        User user = newUser();
        String username = unique("reader");

        ReaderProfile profile = profileRepository.saveAndFlush(new ReaderProfile(user, username, null));

        assertThat(profileRepository.findByUserId(user.getId())).map(ReaderProfile::getId).contains(profile.getId());
        assertThat(profileRepository.findByUsername(username)).isPresent();
        assertThat(profileRepository.existsByUsername(username)).isTrue();
    }

    @Test
    void rejectsSecondProfileForSameUser() {
        User user = newUser();
        profileRepository.saveAndFlush(new ReaderProfile(user, unique("first"), null));

        assertThatThrownBy(() -> profileRepository.saveAndFlush(
                new ReaderProfile(user, unique("second"), null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void rejectsDuplicatedUsername() {
        String username = unique("taken");
        profileRepository.saveAndFlush(new ReaderProfile(newUser(), username, null));

        assertThatThrownBy(() -> profileRepository.saveAndFlush(
                new ReaderProfile(newUser(), username, null)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void persistsFavoriteGenresWithCompositeKey() {
        ReaderProfile profile = profileRepository.saveAndFlush(
                new ReaderProfile(newUser(), unique("fan"), "Bio"));
        UUID fantasy = UUID.randomUUID();
        UUID mystery = UUID.randomUUID();

        favoriteGenreRepository.saveAndFlush(new ReaderFavoriteGenre(profile, fantasy));
        favoriteGenreRepository.saveAndFlush(new ReaderFavoriteGenre(profile, mystery));

        assertThat(favoriteGenreRepository.findByIdProfileId(profile.getId()))
                .extracting(ReaderFavoriteGenre::getGenreId)
                .containsExactlyInAnyOrder(fantasy, mystery);
        assertThat(favoriteGenreRepository.existsById(new ReaderFavoriteGenreId(profile.getId(), fantasy)))
                .isTrue();
    }

    @Test
    void duplicatedFavoriteGenreDoesNotCreateSecondRow() {
        ReaderProfile profile = profileRepository.saveAndFlush(
                new ReaderProfile(newUser(), unique("dup"), null));
        UUID genre = UUID.randomUUID();

        favoriteGenreRepository.saveAndFlush(new ReaderFavoriteGenre(profile, genre));
        favoriteGenreRepository.saveAndFlush(new ReaderFavoriteGenre(profile, genre));

        assertThat(favoriteGenreRepository.findByIdProfileId(profile.getId())).hasSize(1);
    }
}
