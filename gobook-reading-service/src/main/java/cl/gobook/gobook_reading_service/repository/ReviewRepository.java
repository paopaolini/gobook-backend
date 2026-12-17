package cl.gobook.gobook_reading_service.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import cl.gobook.gobook_reading_service.entity.Review;

public interface ReviewRepository extends JpaRepository<Review, UUID> {

    /** RF-022: reseñas de una obra. */
    Page<Review> findByBookId(UUID bookId, Pageable pageable);

    Page<Review> findByUserId(UUID userId, Pageable pageable);

    Optional<Review> findByUserIdAndBookId(UUID userId, UUID bookId);

    boolean existsByUserIdAndBookId(UUID userId, UUID bookId);

    /** Promedio calculado exclusivamente con reseñas de goBook; null si no hay reseñas. */
    @Query("select avg(r.rating) from Review r where r.bookId = :bookId")
    Double findAverageRatingByBookId(@Param("bookId") UUID bookId);

    long countByBookId(UUID bookId);

    /** EP3: métricas del informe de lectura asíncrono. */
    long countByUserId(UUID userId);

    @Query("select avg(r.rating) from Review r where r.userId = :userId")
    Double findAverageRatingByUserId(@Param("userId") UUID userId);
}
