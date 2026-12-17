package cl.gobook.gobook_rabbitmq_admin_service.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * API HTTP de gestión de RabbitMQ, usada solo para listados (lectura).
 * Credenciales: las mismas de spring.rabbitmq.* (usuario de mínimo privilegio,
 * etiqueta management); vhost: spring.rabbitmq.virtual-host.
 */
@Validated
@ConfigurationProperties(prefix = "gobook.rabbitmq-admin.management")
public record ManagementProperties(
        @NotBlank @Pattern(regexp = "^https?://[^\\s]+$") String url,
        @Min(500) @Max(30000) int timeoutMs) {
}
