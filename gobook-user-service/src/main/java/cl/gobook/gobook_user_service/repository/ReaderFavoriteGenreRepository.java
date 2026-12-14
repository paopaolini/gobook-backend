package cl.gobook.gobook_user_service.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import cl.gobook.gobook_user_service.entity.ReaderFavoriteGenre;
import cl.gobook.gobook_user_service.entity.ReaderFavoriteGenreId;

public interface ReaderFavoriteGenreRepository
        extends JpaRepository<ReaderFavoriteGenre, ReaderFavoriteGenreId> {

    List<ReaderFavoriteGenre> findByIdProfileId(UUID profileId);
}
