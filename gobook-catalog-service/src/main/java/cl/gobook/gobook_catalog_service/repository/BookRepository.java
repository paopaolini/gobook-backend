package cl.gobook.gobook_catalog_service.repository;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_catalog_service.entity.Book;

public interface BookRepository extends JpaRepository<Book, UUID> {

    /** RF-013: búsqueda por título. */
    Page<Book> findByTitleContainingIgnoreCase(String title, Pageable pageable);

    /** RF-013: búsqueda por autor. */
    Page<Book> findDistinctByAuthorsNameContainingIgnoreCase(String authorName, Pageable pageable);

    /** RF-014: filtro por género. */
    Page<Book> findDistinctByGenresId(UUID genreId, Pageable pageable);
}
