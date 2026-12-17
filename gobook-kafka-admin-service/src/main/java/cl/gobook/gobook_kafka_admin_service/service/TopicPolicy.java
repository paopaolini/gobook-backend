package cl.gobook.gobook_kafka_admin_service.service;

import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_kafka_admin_service.config.KafkaAdminProperties;

/**
 * Reglas de nombres y protección (sin acceso a Kafka):
 * - internos: prefijo "_" (p. ej. __consumer_offsets, __transaction_state);
 * - de negocio: lista configurada (dueño: Reading Service);
 * - DLT: sufijo configurado (dueño: Analytics Service).
 * Los protegidos no se crean ni eliminan desde esta API.
 */
@Component
public class TopicPolicy {

    private final KafkaAdminProperties properties;
    private final Pattern allowed;

    public TopicPolicy(KafkaAdminProperties properties) {
        this.properties = properties;
        this.allowed = Pattern.compile(properties.allowedNamePattern());
    }

    public boolean isInternal(String name) {
        return name.startsWith("_");
    }

    public boolean isProtected(String name) {
        return isInternal(name) || properties.protectedTopics().contains(name)
                || properties.protectedSuffixes().stream().anyMatch(name::endsWith);
    }

    /** Nombre consultable: administrable o protegido existente (lectura permitida). */
    public void requireReadableName(String name) {
        if (name == null || name.isBlank() || name.length() > 249 || !name.matches("[A-Za-z0-9._-]+")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Invalid topic name.");
        }
    }

    /** Operaciones de escritura: patrón gobook.*, longitud máxima y no protegido. */
    public void requireManageable(String name) {
        requireReadableName(name);
        if (isProtected(name)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PROTECTED_TOPIC",
                    "Business, internal and dead-letter topics cannot be modified through this API.");
        }
        if (name.length() > properties.maxNameLength() || !allowed.matcher(name).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Topic name is not allowed.");
        }
    }

    /** Coherencia entre parámetros y tamaño real del clúster. */
    public void requireConsistent(int partitions, short replicationFactor, int minInsyncReplicas, Long retentionMs,
            int brokers) {
        if (partitions > properties.maxPartitions()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_PARTITIONS", "Too many partitions.");
        }
        if (replicationFactor > brokers) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REPLICATION_EXCEEDS_BROKERS",
                    "Replication factor " + replicationFactor + " exceeds available brokers (" + brokers + ").");
        }
        if (minInsyncReplicas > replicationFactor) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_MIN_ISR",
                    "min.insync.replicas cannot exceed the replication factor.");
        }
        if (retentionMs != null && retentionMs > properties.maxRetentionMs()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RETENTION", "Retention exceeds the maximum.");
        }
    }
}
