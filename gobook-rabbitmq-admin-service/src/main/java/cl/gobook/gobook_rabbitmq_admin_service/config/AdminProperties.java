package cl.gobook.gobook_rabbitmq_admin_service.config;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Política centralizada de recursos administrables (prefijo gobook.rabbitmq-admin).
 * Los prefijos protegidos corresponden a la topología esencial de EP3.
 */
@Validated
@ConfigurationProperties(prefix = "gobook.rabbitmq-admin")
public record AdminProperties(
        @NotBlank String allowedNamePattern,
        @Min(16) @Max(255) int maxNameLength,
        @NotEmpty List<@NotBlank String> protectedPrefixes) {
}
