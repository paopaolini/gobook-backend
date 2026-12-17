package cl.gobook.gobook_kafka_admin_service.config;

import java.util.List;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Política centralizada de administración de Kafka (prefijo gobook.kafka-admin). */
@Validated
@ConfigurationProperties(prefix = "gobook.kafka-admin")
public record KafkaAdminProperties(
        @NotBlank String allowedNamePattern,
        @Min(1) @Max(249) int maxNameLength,
        @Min(1) @Max(12) int maxPartitions,
        @Min(1) @Max(3) short defaultReplicationFactor,
        @Min(1) @Max(3) int defaultMinInsyncReplicas,
        @Min(60000) long maxRetentionMs,
        @Min(1000) int requestTimeoutMs,
        @NotNull List<String> protectedTopics,
        @NotNull List<String> protectedSuffixes) {
}
