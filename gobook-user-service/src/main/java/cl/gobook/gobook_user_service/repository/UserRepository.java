package cl.gobook.gobook_user_service.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_user_service.entity.User;

public interface UserRepository extends JpaRepository<User, UUID> {

    /** Resuelve la identidad externa validada (claims iss + sub). */
    Optional<User> findByIdentityIssuerAndExternalSubject(String identityIssuer, String externalSubject);
}
