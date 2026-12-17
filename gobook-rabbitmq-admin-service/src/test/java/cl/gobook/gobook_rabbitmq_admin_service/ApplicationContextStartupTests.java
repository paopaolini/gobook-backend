package cl.gobook.gobook_rabbitmq_admin_service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import cl.gobook.gobook_rabbitmq_admin_service.controller.RabbitAdminController;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitAdminService;
import cl.gobook.gobook_rabbitmq_admin_service.service.RabbitManagementQueryService;

/**
 * Arranque del contexto Spring completo con los beans reales (sin mocks), para
 * detectar errores de inyección (p. ej. varios constructores sin @Autowired).
 * No usa el broker real: AMQP y la API de gestión apuntan a un puerto inalcanzable,
 * y ninguna conexión se abre durante el arranque.
 */
@SpringBootTest
class ApplicationContextStartupTests {

    @DynamicPropertySource
    static void isolatedFromRealBroker(DynamicPropertyRegistry registry) {
        registry.add("spring.rabbitmq.host", () -> "127.0.0.1");
        registry.add("spring.rabbitmq.port", () -> "1");
        // Valor aleatorio por ejecución: no es una credencial real.
        registry.add("RABBITMQ_ADMIN_SERVICE_PASSWORD", () -> UUID.randomUUID().toString());
        registry.add("gobook.rabbitmq-admin.management.url", () -> "http://127.0.0.1:1");
    }

    @Autowired
    private ApplicationContext context;

    @Test
    void contextStartsWithRealControllerAndServices() {
        assertThat(context.getBean(RabbitAdminController.class)).isNotNull();
        assertThat(context.getBean(RabbitAdminService.class)).isNotNull();
        assertThat(context.getBean(RabbitManagementQueryService.class)).isNotNull();
    }
}
