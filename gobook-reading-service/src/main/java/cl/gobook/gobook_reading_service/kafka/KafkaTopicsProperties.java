package cl.gobook.gobook_reading_service.kafka;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración centralizada de los tópicos de negocio de EP5 (prefijo gobook.kafka).
 * Reading Service es el productor y dueño de ambos tópicos.
 */
@Validated
@ConfigurationProperties(prefix = "gobook.kafka")
public record KafkaTopicsProperties(@Valid @NotNull Topic readingEvents, @Valid @NotNull Topic reviewEvents) {

    public record Topic(
            @NotBlank String name,
            @Min(1) @Max(12) int partitions,
            @Min(1) @Max(3) short replicas,
            @Min(1) @Max(3) int minInsyncReplicas,
            @Min(60000) long retentionMs,
            @Pattern(regexp = "delete|compact|compact,delete") String cleanupPolicy) {
    }
}
