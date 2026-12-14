package cl.gobook.gobook_catalog_service.repository;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_catalog_service.entity.Author;

public interface AuthorRepository extends JpaRepository<Author, UUID> {
}
