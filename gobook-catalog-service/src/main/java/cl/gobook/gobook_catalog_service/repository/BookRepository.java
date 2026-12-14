package cl.gobook.gobook_catalog_service.repository;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.enums.BookStatus;

public interface BookRepository extends JpaRepository<Book, UUID> {

    /** RF-013: búsqueda por título. */
    Page<Book> findByTitleContainingIgnoreCase(String title, Pageable pageable);

    /** RF-013: búsqueda por autor. */
    Page<Book> findDistinctByAuthorsNameContainingIgnoreCase(String authorName, Pageable pageable);

    /** RF-014: filtro por género. */
    Page<Book> findDistinctByGenresId(UUID genreId, Pageable pageable);

    /** API-005: catálogo para lectores (solo un estado, p. ej. ACTIVE). */
    Page<Book> findByStatus(BookStatus status, Pageable pageable);

    /** API-005: catálogo filtrado por género local. */
    Page<Book> findDistinctByStatusAndGenresId(BookStatus status, UUID genreId, Pageable pageable);

    /**
     * API-007: búsqueda local por título y/o autor. Los patrones nunca son
     * null ("%" cuando el criterio no se usa) para evitar parámetros sin tipo.
     */
    @Query(value = """
            select distinct b from Book b left join b.authors a
            where b.status = :status
              and lower(b.title) like :titlePattern
              and (:anyAuthor = true or lower(a.name) like :authorPattern)
            """,
            countQuery = """
            select count(distinct b) from Book b left join b.authors a
            where b.status = :status
              and lower(b.title) like :titlePattern
              and (:anyAuthor = true or lower(a.name) like :authorPattern)
            """)
    Page<Book> searchLocal(
            @Param("status") BookStatus status,
            @Param("titlePattern") String titlePattern,
            @Param("anyAuthor") boolean anyAuthor,
            @Param("authorPattern") String authorPattern,
            Pageable pageable);
}
