package cl.gobook.gobook_user_service.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_user_service.entity.ReaderProfile;

public interface ReaderProfileRepository extends JpaRepository<ReaderProfile, UUID> {

    Optional<ReaderProfile> findByUserId(UUID userId);

    Optional<ReaderProfile> findByUsername(String username);

    boolean existsByUsername(String username);

    /** Consulta por lotes de nombres de usuario (reseñas agregadas por el BFF). */
    java.util.List<ReaderProfile> findByUserIdIn(java.util.Collection<UUID> userIds);
}
