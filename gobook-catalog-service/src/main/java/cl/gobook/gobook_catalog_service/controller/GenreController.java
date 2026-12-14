package cl.gobook.gobook_catalog_service.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.GenreResponse;
import cl.gobook.gobook_catalog_service.service.CatalogService;

/** API-008: géneros locales activos (no se derivan de Open Library). */
@RestController
public class GenreController {

    private final CatalogService catalogService;

    public GenreController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/api/v1/genres")
    public List<GenreResponse> listGenres() {
        return catalogService.listGenres();
    }
}
