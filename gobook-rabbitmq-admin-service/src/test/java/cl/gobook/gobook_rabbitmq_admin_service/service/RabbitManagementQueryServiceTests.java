package cl.gobook.gobook_rabbitmq_admin_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.rabbitmq.autoconfigure.RabbitProperties;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import cl.gobook.gobook_rabbitmq_admin_service.config.AdminProperties;
import cl.gobook.gobook_rabbitmq_admin_service.config.ManagementProperties;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.BindingSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.ExchangeSummary;
import cl.gobook.gobook_rabbitmq_admin_service.dto.ListingDtos.QueueSummary;

/** Listados vía API HTTP de gestión con servidor simulado: URL, vhost, auth, filtrado y errores. */
class RabbitManagementQueryServiceTests {

    private static final String BASE = "http://mgmt.test:15672";
    private static final String USER = "gobook_rabbitadmin_mq";
    // Contraseña aleatoria por ejecución (no es una credencial real).
    private static final String PASSWORD = UUID.randomUUID().toString();

    private MockRestServiceServer server;
    private RabbitManagementQueryService service;

    @BeforeEach
    void setUp() {
        RabbitProperties rabbit = new RabbitProperties();
        rabbit.setUsername(USER);
        rabbit.setPassword(PASSWORD);
        rabbit.setVirtualHost("gobook");
        ResourceNamePolicy policy = new ResourceNamePolicy(new AdminProperties(
                "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$", 120, List.of("gobook.reports", "gobook.notifications")));
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        service = new RabbitManagementQueryService(builder, new ManagementProperties(BASE, 5000), rabbit, policy);
    }

    private static String basicAuth() {
        return "Basic " + Base64.getEncoder().encodeToString((USER + ":" + PASSWORD)
                .getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void listsQueuesOfTheConfiguredVhostWithMinimalColumnsAndProtectionFlag() {
        server.expect(requestTo(BASE + "/api/queues/gobook?columns=name,type,durable,messages,consumers"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("Authorization", basicAuth()))
                .andRespond(withSuccess("""
                        [{"name":"gobook.reports.generate","type":"quorum","durable":true,"messages":2,"consumers":1},
                         {"name":"gobook.demo.queue","type":"quorum","durable":true}]
                        """, MediaType.APPLICATION_JSON));

        List<QueueSummary> queues = service.listQueues();

        assertThat(queues).extracting(QueueSummary::name).containsExactly("gobook.demo.queue",
                "gobook.reports.generate");
        assertThat(queues.get(0).messages()).isZero();
        assertThat(queues.get(0).protectedResource()).isFalse();
        assertThat(queues.get(1).protectedResource()).isTrue();
        assertThat(queues.get(1).consumers()).isEqualTo(1);
        server.verify();
    }

    @Test
    void exchangesOmitDefaultAndMarkBuiltInsAsProtected() {
        server.expect(requestTo(BASE + "/api/exchanges/gobook?columns=name,type,durable"))
                .andRespond(withSuccess("""
                        [{"name":"","type":"direct","durable":true},
                         {"name":"amq.topic","type":"topic","durable":true},
                         {"name":"gobook.demo.x","type":"direct","durable":true}]
                        """, MediaType.APPLICATION_JSON));

        List<ExchangeSummary> exchanges = service.listExchanges();

        assertThat(exchanges).extracting(ExchangeSummary::name).containsExactly("amq.topic", "gobook.demo.x");
        assertThat(exchanges).extracting(ExchangeSummary::protectedResource).containsExactly(true, false);
    }

    @Test
    void bindingsOmitImplicitDefaultExchangeBindings() {
        server.expect(requestTo(BASE + "/api/bindings/gobook?columns=source,destination,destination_type,routing_key"))
                .andRespond(withSuccess("""
                        [{"source":"","destination":"gobook.demo.queue","destination_type":"queue","routing_key":"gobook.demo.queue"},
                         {"source":"gobook.demo.x","destination":"gobook.demo.queue","destination_type":"queue","routing_key":"demo"},
                         {"source":"gobook.reports","destination":"gobook.reports.generate","destination_type":"queue","routing_key":"reports.generate"}]
                        """, MediaType.APPLICATION_JSON));

        List<BindingSummary> bindings = service.listBindings();

        assertThat(bindings).hasSize(2);
        assertThat(bindings.get(0).source()).isEqualTo("gobook.demo.x");
        assertThat(bindings.get(0).routingKey()).isEqualTo("demo");
        assertThat(bindings.get(0).protectedResource()).isFalse();
        assertThat(bindings.get(1).protectedResource()).isTrue();
    }

    @Test
    void brokerAuthenticationFailureIsTranslatedWithoutDetails() {
        server.expect(requestTo(BASE + "/api/queues/gobook?columns=name,type,durable,messages,consumers"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\":\"not_authorised\"}"));

        assertThatThrownBy(service::listQueues).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
            assertThat(e.code()).isEqualTo("MANAGEMENT_ACCESS_DENIED");
            assertThat(e.getMessage()).doesNotContain("not_authorised").doesNotContain(PASSWORD);
        });
    }

    @Test
    void unreachableBrokerIsServiceUnavailable() {
        server.expect(requestTo(BASE + "/api/exchanges/gobook?columns=name,type,durable"))
                .andRespond(withException(new IOException("connection refused")));

        assertThatThrownBy(service::listExchanges).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(e.code()).isEqualTo("MANAGEMENT_UNAVAILABLE");
        });
    }
}
