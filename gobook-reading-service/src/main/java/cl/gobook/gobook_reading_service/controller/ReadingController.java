package cl.gobook.gobook_reading_service.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_reading_service.client.ExternalChecks;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateLibraryEntryRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.CreateReviewRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.LibraryEntryResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.PageResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.RatingSummaryResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.ReviewResponse;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.UpdateReadingStatusRequest;
import cl.gobook.gobook_reading_service.dto.ReadingDtos.UpdateReviewRequest;
import cl.gobook.gobook_reading_service.enums.ReadingStatus;
import cl.gobook.gobook_reading_service.service.ReadingService;

/**
 * API-010 a API-016 y valoración interna. El usuario se resuelve en cada
 * solicitud consultando a User Service con el mismo token (sin caché, EP1);
 * las llamadas remotas se hacen antes de abrir transacciones locales.
 */
@RestController
public class ReadingController {

    private final ExternalChecks checks;
    private final ReadingService readingService;

    public ReadingController(ExternalChecks checks, ReadingService readingService) {
        this.checks = checks;
        this.readingService = readingService;
    }

    @GetMapping("/api/v1/me/library")
    public PageResponse<LibraryEntryResponse> library(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return readingService.library(checks.currentUserId(jwt.getTokenValue()), status, page, size, sort);
    }

    @PostMapping("/api/v1/me/library")
    @ResponseStatus(HttpStatus.CREATED)
    public LibraryEntryResponse addEntry(@AuthenticationPrincipal Jwt jwt, @RequestBody CreateLibraryEntryRequest request) {
        ReadingStatus status = readingService.validateNewEntry(request);
        UUID userId = checks.currentUserId(jwt.getTokenValue());
        checks.requireBook(request.bookId(), jwt.getTokenValue());
        return readingService.addEntry(userId, request.bookId(), status);
    }

    @PatchMapping("/api/v1/me/library/{id}")
    public LibraryEntryResponse updateEntry(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody UpdateReadingStatusRequest request) {
        UUID userId = checks.currentUserId(jwt.getTokenValue());
        return readingService.updateStatus(userId, id, request == null ? null : request.status());
    }

    @GetMapping("/api/v1/books/{id}/reviews")
    public PageResponse<ReviewResponse> reviews(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return readingService.reviews(id, checks.currentUserId(jwt.getTokenValue()), page, size, sort);
    }

    @PostMapping("/api/v1/books/{id}/reviews")
    @ResponseStatus(HttpStatus.CREATED)
    public ReviewResponse createReview(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody CreateReviewRequest request) {
        UUID userId = checks.currentUserId(jwt.getTokenValue());
        checks.requireBook(id, jwt.getTokenValue());
        return readingService.createReview(userId, id, request);
    }

    @PatchMapping("/api/v1/reviews/{id}")
    public ReviewResponse updateReview(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @RequestBody UpdateReviewRequest request) {
        return readingService.updateReview(checks.currentUserId(jwt.getTokenValue()), id, request);
    }

    @DeleteMapping("/api/v1/reviews/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReview(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        readingService.deleteReview(checks.currentUserId(jwt.getTokenValue()), id);
    }

    /** Interno (solo BFF): valoración real calculada con reseñas de goBook. */
    @GetMapping("/api/v1/internal/books/{id}/rating")
    public RatingSummaryResponse rating(@PathVariable UUID id) {
        return readingService.rating(id);
    }
}
