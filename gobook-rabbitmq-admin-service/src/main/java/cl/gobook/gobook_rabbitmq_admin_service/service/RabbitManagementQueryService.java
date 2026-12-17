package cl.gobook.gobook_rabbitmq_admin_service.service;

import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import cl.gobook.gobook_rabbitmq_admin_service.config.ManagementProperties;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.BindingSource;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.BindingSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.ExchangeSource;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.ExchangeSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.QueueSource;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.QueueSummary;

/**
 * Listados de colas, exchanges y bindings del vhost configurado mediante la API
 * HTTP de gestión (solo GET). AMQP no permite listar recursos. El usuario tiene
 * únicamente la etiqueta management: ve solo su vhost y no puede administrar el broker.
 */
@Service
@EnableConfigurationProperties(ManagementProperties.class)
public class RabbitManagementQueryService {

    private static final Logger log = LoggerFactory.getLogger(RabbitManagementQueryService.class);

    private final RestClient client;
    private final String vhost;
    private final ResourceNamePolicy policy;

    /** Constructor de inyección (explícito: la clase tiene otro constructor para pruebas). */
    @Autowired
    public RabbitManagementQueryService(ManagementProperties management, RabbitProperties rabbit,
            ResourceNamePolicy policy) {
        this(RestClient.builder().requestFactory(requestFactory(management.timeoutMs())), management, rabbit,
                policy);
    }

    /** Constructor para pruebas: permite enlazar un servidor HTTP simulado al builder. */
    RabbitManagementQueryService(RestClient.Builder builder, ManagementProperties management,
            RabbitProperties rabbit, ResourceNamePolicy policy) {
        this.client = builder
                .baseUrl(management.url())
                .defaultHeaders(h -> h.setBasicAuth(rabbit.getUsername(), Objects.requireNonNullElse(
                        rabbit.getPassword(), "")))
                .build();
        this.vhost = rabbit.getVirtualHost() == null ? "/" : rabbit.getVirtualHost();
        this.policy = policy;
    }

    private static SimpleClientHttpRequestFactory requestFactory(int timeoutMs) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(timeoutMs);
        factory.setReadTimeout(timeoutMs);
        return factory;
    }

    public List<QueueSummary> listQueues() {
        QueueSource[] source = get("/api/queues/{vhost}?columns=name,type,durable,messages,consumers",
                QueueSource[].class);
        return Arrays.stream(source)
                .map(q -> new QueueSummary(q.name(), q.type(), Boolean.TRUE.equals(q.durable()),
                        q.messages() == null ? 0 : q.messages(), q.consumers() == null ? 0 : q.consumers(),
                        isProtected(q.name())))
                .sorted(Comparator.comparing(QueueSummary::name))
                .toList();
    }

    /** Omite el exchange por defecto (nombre vacío); amq.* se marca como protegido. */
    public List<ExchangeSummary> listExchanges() {
        ExchangeSource[] source = get("/api/exchanges/{vhost}?columns=name,type,durable", ExchangeSource[].class);
        return Arrays.stream(source)
                .filter(e -> e.name() != null && !e.name().isEmpty())
                .map(e -> new ExchangeSummary(e.name(), e.type(), Boolean.TRUE.equals(e.durable()),
                        isProtected(e.name())))
                .sorted(Comparator.comparing(ExchangeSummary::name))
                .toList();
    }

    /** Omite los bindings implícitos del exchange por defecto. */
    public List<BindingSummary> listBindings() {
        BindingSource[] source = get(
                "/api/bindings/{vhost}?columns=source,destination,destination_type,routing_key",
                BindingSource[].class);
        return Arrays.stream(source)
                .filter(b -> b.source() != null && !b.source().isEmpty())
                .map(b -> new BindingSummary(b.source(), b.destination(), b.destinationType(), b.routingKey(),
                        isProtected(b.source()) || isProtected(b.destination())))
                .sorted(Comparator.comparing(BindingSummary::source).thenComparing(BindingSummary::destination))
                .toList();
    }

    private boolean isProtected(String name) {
        return name == null || name.startsWith("amq.") || policy.isProtected(name);
    }

    private <T> T get(String uri, Class<T> type) {
        try {
            T body = client.get().uri(uri, vhost).retrieve().body(type);
            if (body == null) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MANAGEMENT_ERROR", "Empty response from broker.");
            }
            return body;
        } catch (RestClientResponseException e) {
            log.warn("API de gestión RabbitMQ respondió estado {}", e.getStatusCode().value());
            if (e.getStatusCode().value() == 401 || e.getStatusCode().value() == 403) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "MANAGEMENT_ACCESS_DENIED",
                        "The service account is not allowed to query the broker.");
            }
            throw new ApiException(HttpStatus.BAD_GATEWAY, "MANAGEMENT_ERROR", "Broker query failed.");
        } catch (ResourceAccessException e) {
            log.warn("API de gestión RabbitMQ no disponible: {}", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "MANAGEMENT_UNAVAILABLE",
                    "Broker management API unavailable.");
        } catch (RestClientException e) {
            log.warn("Respuesta inválida de la API de gestión: {}", e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "MANAGEMENT_ERROR", "Broker query failed.");
        }
    }
}
