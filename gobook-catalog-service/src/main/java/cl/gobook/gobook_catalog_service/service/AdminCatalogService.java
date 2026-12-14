package cl.gobook.gobook_catalog_service.service;

import java.time.Year;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import cl.gobook.gobook_catalog_service.entity.Book;
import cl.gobook.gobook_catalog_service.entity.Genre;
import cl.gobook.gobook_catalog_service.enums.BookStatus;
import cl.gobook.gobook_catalog_service.enums.GenreStatus;
import cl.gobook.gobook_catalog_service.repository.BookRepository;
import cl.gobook.gobook_catalog_service.repository.GenreRepository;

/**
 * Administración del catálogo (API-018 a API-020). API-017 reutiliza
 * BookImportService. Campos null u omitidos no se modifican (PATCH, D4).
 * No modifica identificadores externos ni ediciones; los géneros no se
 * eliminan físicamente (se desactivan con status INACTIVE).
 */
@Service
public class AdminCatalogService {

    public record AdminBookResponse(
            UUID id, String title, String synopsis, Integer originalPublicationYear, List<UUID> genreIds, String status) {
    }

    public record AdminGenreResponse(UUID id, String name, String description, String status) {
    }

    private final BookRepository bookRepository;
    private final GenreRepository genreRepository;

    public AdminCatalogService(BookRepository bookRepository, GenreRepository genreRepository) {
        this.bookRepository = bookRepository;
        this.genreRepository = genreRepository;
    }

    @Transactional
    public AdminBookResponse updateBook(UUID id, String title, String synopsis, Integer year,
            List<UUID> genreIds, String status) {
        Book book = bookRepository.findById(id).orElseThrow(BookNotFoundException::new);
        if (title != null) {
            String value = title.strip();
            if (value.isEmpty() || value.length() > 500) {
                throw new InvalidRequestException("title must have 1 to 500 characters.");
            }
            book.setTitle(value);
        }
        if (synopsis != null) {
            book.setSynopsis(synopsis.isBlank() ? null : synopsis.strip());
        }
        if (year != null) {
            if (year < 1 || year > Year.now().getValue() + 1) {
                throw new InvalidRequestException("originalPublicationYear is out of range.");
            }
            book.setOriginalPublicationYear(year);
        }
        if (status != null) {
            book.setStatus(parse(BookStatus.class, status));
        }
        if (genreIds != null) {
            Set<UUID> requested = new HashSet<>(genreIds);
            if (requested.contains(null) || requested.size() > 20) {
                throw new InvalidRequestException("genreIds must contain at most 20 valid identifiers.");
            }
            List<Genre> genres = genreRepository.findAllById(requested);
            if (genres.size() != requested.size()) {
                throw new GenreNotFoundException();
            }
            book.getGenres().clear();
            genres.forEach(book::addGenre);
        }
        Book saved = bookRepository.saveAndFlush(book);
        return new AdminBookResponse(saved.getId(), saved.getTitle(), saved.getSynopsis(),
                saved.getOriginalPublicationYear(), saved.getGenres().stream().map(Genre::getId).toList(),
                saved.getStatus().name());
    }

    @Transactional
    public AdminGenreResponse createGenre(String name, String description) {
        String value = validName(name);
        if (genreRepository.existsByName(value)) {
            throw new ConflictException("GENRE_ALREADY_EXISTS", "The genre already exists.");
        }
        return toResponse(genreRepository.saveAndFlush(new Genre(value, blankToNull(description))));
    }

    @Transactional
    public AdminGenreResponse updateGenre(UUID id, String name, String description, String status) {
        Genre genre = genreRepository.findById(id).orElseThrow(GenreNotFoundException::new);
        if (name != null) {
            String value = validName(name);
            if (!value.equals(genre.getName()) && genreRepository.existsByName(value)) {
                throw new ConflictException("GENRE_ALREADY_EXISTS", "The genre already exists.");
            }
            genre.setName(value);
        }
        if (description != null) {
            genre.setDescription(blankToNull(description));
        }
        if (status != null) {
            genre.setStatus(parse(GenreStatus.class, status));
        }
        return toResponse(genreRepository.saveAndFlush(genre));
    }

    private static String validName(String name) {
        String value = name == null ? "" : name.strip();
        if (value.isEmpty() || value.length() > 100) {
            throw new InvalidRequestException("name must have 1 to 100 characters.");
        }
        return value;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        try {
            return Enum.valueOf(type, value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new InvalidRequestException("status must be ACTIVE or INACTIVE.");
        }
    }

    private static AdminGenreResponse toResponse(Genre genre) {
        return new AdminGenreResponse(genre.getId(), genre.getName(), genre.getDescription(), genre.getStatus().name());
    }
}
