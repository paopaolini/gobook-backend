package cl.gobook.gobook_catalog_service.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_catalog_service.entity.Genre;
import cl.gobook.gobook_catalog_service.enums.GenreStatus;

public interface GenreRepository extends JpaRepository<Genre, UUID> {

    Optional<Genre> findByName(String name);

    boolean existsByName(String name);

    List<Genre> findByStatusOrderByNameAsc(GenreStatus status);
}
