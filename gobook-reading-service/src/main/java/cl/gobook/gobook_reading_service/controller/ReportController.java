package cl.gobook.gobook_reading_service.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_reading_service.client.ExternalChecks;
import cl.gobook.gobook_reading_service.dto.ReportDtos.ReportResponse;
import cl.gobook.gobook_reading_service.dto.ReportDtos.ReportTicket;
import cl.gobook.gobook_reading_service.messaging.reports.ReportRequestProducer;
import cl.gobook.gobook_reading_service.service.ReportService;

/**
 * Informes de lectura asíncronos (EP3). Solo con el perfil messaging.
 * Protegido por SecurityConfig (/api/**: JWT, scope y rol READER o ADMIN);
 * el propietario se obtiene del JWT, nunca del cliente.
 *
 * La solicitud se confirma en la base de datos y después se publica; si la
 * publicación no se confirma, el informe queda PUBLISH_FAILED (visible) y
 * puede reintentarse con POST /{id}/retry, conservando el mismo eventId.
 */
@RestController
@Profile("messaging")
public class ReportController {

    private final ExternalChecks checks;
    private final ReportService reportService;
    private final ReportRequestProducer producer;

    public ReportController(ExternalChecks checks, ReportService reportService, ReportRequestProducer producer) {
        this.checks = checks;
        this.reportService = reportService;
        this.producer = producer;
    }

    @PostMapping("/api/v1/me/reports")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ReportResponse request(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = checks.currentUserId(jwt.getTokenValue());
        return publish(userId, reportService.requestReport(userId));
    }

    @PostMapping("/api/v1/me/reports/{id}/retry")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public ReportResponse retry(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        UUID userId = checks.currentUserId(jwt.getTokenValue());
        return publish(userId, reportService.prepareRetry(userId, id));
    }

    @GetMapping("/api/v1/me/reports")
    public List<ReportResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return reportService.list(checks.currentUserId(jwt.getTokenValue()));
    }

    @GetMapping("/api/v1/me/reports/{id}")
    public ReportResponse get(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return reportService.get(checks.currentUserId(jwt.getTokenValue()), id);
    }

    private ReportResponse publish(UUID userId, ReportTicket ticket) {
        if (!producer.publish(ticket).isConfirmed()) {
            reportService.markPublishFailed(ticket.reportId());
        }
        return reportService.get(userId, ticket.reportId());
    }
}
