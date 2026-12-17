package cl.gobook.gobook_rabbitmq_admin_service.controller;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.BindingRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateExchangeRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateQueueRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.QueueInfoResponse;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.ResourceResponse;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.BindingSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.ExchangeSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.QueueSummary;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitAdminService;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitManagementQueryService;

/**
 * API REST de administración de RabbitMQ (solo ADMIN con scope gobook-api/access).
 * El controlador solo adapta HTTP; la lógica está en RabbitAdminService.
 */
@RestController
@RequestMapping("/api/v1/admin/rabbitmq")
public class RabbitAdminController {

    private final RabbitAdminService service;
    private final RabbitManagementQueryService queries;

    public RabbitAdminController(RabbitAdminService service, RabbitManagementQueryService queries) {
        this.service = service;
        this.queries = queries;
    }

    // ---- Listados del vhost (API HTTP de gestión, solo lectura)

    @GetMapping("/queues")
    public List<QueueSummary> listQueues() {
        return queries.listQueues();
    }

    @GetMapping("/exchanges")
    public List<ExchangeSummary> listExchanges() {
        return queries.listExchanges();
    }

    @GetMapping("/bindings")
    public List<BindingSummary> listBindings() {
        return queries.listBindings();
    }

    @PostMapping("/queues")
    @ResponseStatus(HttpStatus.CREATED)
    public QueueInfoResponse createQueue(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateQueueRequest request) {
        return service.createQueue(jwt.getSubject(), request);
    }

    @GetMapping("/queues/{name}")
    public QueueInfoResponse getQueue(@PathVariable String name) {
        return service.getQueue(name);
    }

    /** Por defecto solo elimina colas sin consumidores y vacías. */
    @DeleteMapping("/queues/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteQueue(@AuthenticationPrincipal Jwt jwt, @PathVariable String name,
            @RequestParam(defaultValue = "true") boolean ifUnused,
            @RequestParam(defaultValue = "true") boolean ifEmpty) {
        service.deleteQueue(jwt.getSubject(), name, ifUnused, ifEmpty);
    }

    @PostMapping("/exchanges")
    @ResponseStatus(HttpStatus.CREATED)
    public ResourceResponse createExchange(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody CreateExchangeRequest request) {
        service.createExchange(jwt.getSubject(), request);
        return new ResourceResponse("exchange", request.name(), "CREATED");
    }

    @DeleteMapping("/exchanges/{name}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteExchange(@AuthenticationPrincipal Jwt jwt, @PathVariable String name) {
        service.deleteExchange(jwt.getSubject(), name);
    }

    @PostMapping("/bindings")
    @ResponseStatus(HttpStatus.CREATED)
    public ResourceResponse createBinding(@AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody BindingRequest request) {
        service.createBinding(jwt.getSubject(), request);
        return new ResourceResponse("binding", request.exchange() + "->" + request.queue(), "CREATED");
    }

    @DeleteMapping("/bindings")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteBinding(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody BindingRequest request) {
        service.deleteBinding(jwt.getSubject(), request);
    }
}
