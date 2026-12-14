package cl.gobook.gobook_catalog_service.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookRequest;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService.AdminBookResponse;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService.AdminGenreResponse;
import cl.gobook.gobook_catalog_service.service.BookImportService;
import jakarta.validation.Valid;

/** API-017 a API-020. Requiere ROLE_ADMIN (SecurityConfig). */
@RestController
public class AdminController {

    public record UpdateBookRequest(
            String title, String synopsis, Integer originalPublicationYear, List<UUID> genreIds, String status) {
    }

    public record GenreRequest(String name, String description, String status) {
    }

    private final BookImportService importService;
    private final AdminCatalogService adminService;

    public AdminController(BookImportService importService, AdminCatalogService adminService) {
        this.importService = importService;
        this.adminService = adminService;
    }

    /** API-017: reutiliza la importación idempotente del Sprint 5 (201 nueva, 200 existente). */
    @PostMapping("/api/v1/admin/books/import")
    public ResponseEntity<ResolveBookResponse> importBook(@Valid @RequestBody ResolveBookRequest request) {
        ResolveBookResponse response = importService.resolve(request.provider(), request.externalId());
        return ResponseEntity.status(response.created() ? HttpStatus.CREATED : HttpStatus.OK).body(response);
    }

    @PatchMapping("/api/v1/admin/books/{id}")
    public AdminBookResponse updateBook(@PathVariable UUID id, @RequestBody UpdateBookRequest request) {
        return adminService.updateBook(id, request.title(), request.synopsis(), request.originalPublicationYear(),
                request.genreIds(), request.status());
    }

    @PostMapping("/api/v1/admin/genres")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminGenreResponse createGenre(@RequestBody GenreRequest request) {
        return adminService.createGenre(request.name(), request.description());
    }

    @PatchMapping("/api/v1/admin/genres/{id}")
    public AdminGenreResponse updateGenre(@PathVariable UUID id, @RequestBody GenreRequest request) {
        return adminService.updateGenre(id, request.name(), request.description(), request.status());
    }
}
