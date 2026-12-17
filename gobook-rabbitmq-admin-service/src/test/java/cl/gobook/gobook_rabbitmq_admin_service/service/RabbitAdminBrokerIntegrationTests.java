package cl.gobook.gobook_rabbitmq_admin_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import cl.gobook.gobook_rabbitmq_admin_service.config.AdminProperties;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.BindingRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateExchangeRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateQueueRequest;

/**
 * RabbitAdminService contra RabbitMQ 4.4.2 real (imagen fijada por digest),
 * conectado con un usuario restringido con la MISMA regex de permisos que
 * gobook_rabbitadmin_mq: verifica las tres capas de protección.
 */
@Testcontainers
class RabbitAdminBrokerIntegrationTests {

    static final String PERMISSIONS = "^gobook\\.(?!(reports|notifications)(\\.|$)).+$";
    static final String USER = "gobook_rabbitadmin_test";
    static final String ACTOR = "test-admin-sub";

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName
            .parse("rabbitmq@sha256:53c360f1f7622315f4c38615bc3b6f52a4cbfe331f248049083e5a80a73be38a")
            .asCompatibleSubstituteFor("rabbitmq"));

    private static CachingConnectionFactory restricted;
    private static CachingConnectionFactory superuser;
    private static RabbitAdmin restrictedAdmin;
    private static RabbitAdminService service;

    @BeforeAll
    static void setUp() throws Exception {
        // Contraseña efímera generada en cada ejecución (contenedor desechable).
        String password = UUID.randomUUID().toString();
        assertThat(RABBIT.execInContainer("rabbitmqctl", "add_user", USER, password).getExitCode()).isZero();
        assertThat(RABBIT.execInContainer("rabbitmqctl", "set_permissions", "-p", "/", USER,
                PERMISSIONS, PERMISSIONS, PERMISSIONS).getExitCode()).isZero();

        restricted = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        restricted.setUsername(USER);
        restricted.setPassword(password);
        restrictedAdmin = new RabbitAdmin(restricted);
        ResourceNamePolicy policy = new ResourceNamePolicy(new AdminProperties(
                "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$", 120, List.of("gobook.reports", "gobook.notifications")));
        service = new RabbitAdminService(restrictedAdmin, new RabbitTemplate(restricted), policy);

        // Recurso esencial existente, creado con el usuario administrador del contenedor.
        superuser = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        superuser.setUsername(RABBIT.getAdminUsername());
        superuser.setPassword(RABBIT.getAdminPassword());
        new RabbitAdmin(superuser).declareQueue(QueueBuilder.durable("gobook.reports.generate").quorum().build());
    }

    @AfterAll
    static void tearDown() {
        restricted.destroy();
        superuser.destroy();
    }

    private static void assertStatus(Runnable call, HttpStatus expected) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.status()).isEqualTo(expected));
    }

    @Test
    void fullLifecycleOfQueueExchangeAndBinding() {
        service.createQueue(ACTOR, new CreateQueueRequest("gobook.demo.lifecycle", "quorum", true, 60000, null));
        service.createExchange(ACTOR, new CreateExchangeRequest("gobook.demo.lifecycle.x", "direct", true));
        BindingRequest binding = new BindingRequest("gobook.demo.lifecycle.x", "gobook.demo.lifecycle", "demo.key",
                null, null);
        service.createBinding(ACTOR, binding);
        assertThat(service.getQueue("gobook.demo.lifecycle").messageCount()).isZero();

        // Exchange con bindings: if-unused impide eliminarlo.
        assertStatus(() -> service.deleteExchange(ACTOR, "gobook.demo.lifecycle.x"), HttpStatus.CONFLICT);

        service.deleteBinding(ACTOR, binding);
        service.deleteExchange(ACTOR, "gobook.demo.lifecycle.x");
        service.deleteQueue(ACTOR, "gobook.demo.lifecycle", true, true);
        assertStatus(() -> service.getQueue("gobook.demo.lifecycle"), HttpStatus.NOT_FOUND);
    }

    @Test
    void duplicatesConflictAndMissingResourcesAreNotFound() {
        service.createQueue(ACTOR, new CreateQueueRequest("gobook.demo.dup", "classic", true, null, null));
        assertStatus(() -> service.createQueue(ACTOR,
                new CreateQueueRequest("gobook.demo.dup", "classic", true, null, null)), HttpStatus.CONFLICT);
        assertStatus(() -> service.createBinding(ACTOR,
                new BindingRequest("gobook.demo.missing.x", "gobook.demo.dup", "k", null, null)), HttpStatus.NOT_FOUND);
        assertStatus(() -> service.deleteExchange(ACTOR, "gobook.demo.missing.x"), HttpStatus.NOT_FOUND);
        service.deleteQueue(ACTOR, "gobook.demo.dup", true, true);
    }

    @Test
    void nonEmptyQueueIsNotDeletedByDefault() throws InterruptedException {
        service.createQueue(ACTOR, new CreateQueueRequest("gobook.demo.full", "classic", true, null, null));
        // El usuario restringido no puede publicar en el exchange por defecto (amq.default).
        new RabbitTemplate(superuser).convertAndSend("", "gobook.demo.full", "payload");
        for (int i = 0; i < 50 && service.getQueue("gobook.demo.full").messageCount() == 0; i++) {
            Thread.sleep(100);
        }
        assertThat(service.getQueue("gobook.demo.full").messageCount()).isEqualTo(1);
        assertStatus(() -> service.deleteQueue(ACTOR, "gobook.demo.full", true, true), HttpStatus.CONFLICT);
        service.deleteQueue(ACTOR, "gobook.demo.full", true, false);
    }

    @Test
    void nonEmptyQuorumQueueIsProtectedByApplicationCheck() throws InterruptedException {
        service.createQueue(ACTOR, new CreateQueueRequest("gobook.demo.qfull", "quorum", true, null, null));
        new RabbitTemplate(superuser).convertAndSend("", "gobook.demo.qfull", "payload");
        for (int i = 0; i < 50 && service.getQueue("gobook.demo.qfull").messageCount() == 0; i++) {
            Thread.sleep(100);
        }
        assertStatus(() -> service.deleteQueue(ACTOR, "gobook.demo.qfull", true, true), HttpStatus.CONFLICT);
        service.deleteQueue(ACTOR, "gobook.demo.qfull", true, false);
        assertStatus(() -> service.getQueue("gobook.demo.qfull"), HttpStatus.NOT_FOUND);
    }

    @Test
    void headersExchangeBindingUsesArguments() {
        service.createQueue(ACTOR, new CreateQueueRequest("gobook.demo.headers", "classic", true, null, null));
        service.createExchange(ACTOR, new CreateExchangeRequest("gobook.demo.headers.x", "headers", true));
        BindingRequest binding = new BindingRequest("gobook.demo.headers.x", "gobook.demo.headers", null,
                Map.of("format", "pdf"), "all");
        service.createBinding(ACTOR, binding);
        service.deleteBinding(ACTOR, binding);
        service.deleteExchange(ACTOR, "gobook.demo.headers.x");
        service.deleteQueue(ACTOR, "gobook.demo.headers", true, true);
    }

    @Test
    void protectedResourcesCannotBeDeletedOrCreated() {
        assertStatus(() -> service.deleteQueue(ACTOR, "gobook.reports.generate", false, false), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.deleteExchange(ACTOR, "gobook.notifications"), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.createQueue(ACTOR,
                new CreateQueueRequest("gobook.reports.extra", "quorum", true, null, null)), HttpStatus.FORBIDDEN);
        assertStatus(() -> service.createBinding(ACTOR,
                new BindingRequest("gobook.reports", "gobook.demo.any", "k", null, null)), HttpStatus.FORBIDDEN);
        assertThat(new RabbitAdmin(superuser).getQueueProperties("gobook.reports.generate")).isNotNull();
    }

    @Test
    void brokerItselfRefusesProtectedDomainsForTheServiceUser() {
        // Tercera capa: aunque la aplicación fallara, el broker niega el acceso.
        assertThatThrownBy(() -> restrictedAdmin.declareQueue(
                QueueBuilder.durable("gobook.reports.injected").build()))
                .isInstanceOfSatisfying(AmqpException.class,
                        e -> assertThat(RabbitAdminService.translate(e).status()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThatThrownBy(() -> restrictedAdmin.deleteQueue("gobook.reports.generate", false, false))
                .isInstanceOf(AmqpException.class);
        assertThat(new RabbitAdmin(superuser).getQueueProperties("gobook.reports.generate")).isNotNull();
    }
}
