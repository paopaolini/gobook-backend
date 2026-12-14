package cl.gobook.gobook_catalog_service.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookDetailResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookSearchResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.PageResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookRequest;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.service.BookImportService;
import cl.gobook.gobook_catalog_service.service.CatalogService;
import cl.gobook.gobook_catalog_service.service.PageRequests;
import jakarta.validation.Valid;

/**
 * API-005, API-006, API-007 y API-009. La autorización (scope + rol READER
 * o ADMIN) se aplica en SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/books")
public class BookController {

    private final CatalogService catalogService;
    private final BookImportService bookImportService;

    public BookController(CatalogService catalogService, BookImportService bookImportService) {
        this.catalogService = catalogService;
        this.bookImportService = bookImportService;
    }

    @GetMapping
    public PageResponse<BookResponse> listBooks(
            @RequestParam(required = false) UUID genreId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return catalogService.listBooks(genreId, PageRequests.of(page, size, sort));
    }

    @GetMapping("/search")
    public BookSearchResponse search(
            @RequestParam(required = false) String title,
            @RequestParam(required = false) String author,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return catalogService.search(title, author, page, size);
    }

    @GetMapping("/{id}")
    public BookDetailResponse getBook(@PathVariable UUID id) {
        return catalogService.getBook(id);
    }

    /** 201 si la obra se importó; 200 si ya existía (idempotente). */
    @PostMapping("/resolve")
    public ResponseEntity<ResolveBookResponse> resolve(@Valid @RequestBody ResolveBookRequest request) {
        ResolveBookResponse response = bookImportService.resolve(request.provider(), request.externalId());
        return ResponseEntity.status(response.created() ? HttpStatus.CREATED : HttpStatus.OK).body(response);
    }
}
