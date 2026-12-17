package cl.gobook.gobook_kafka_admin_service.dto;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** DTO de la API de administración Kafka (entrada validada con Bean Validation). */
public final class KafkaAdminDtos {

    private KafkaAdminDtos() {
    }

    /**
     * Creación de tópico. replicationFactor y minInsyncReplicas son opcionales:
     * si se omiten se usan los valores por defecto del clúster de 3 brokers (3 y 2).
     */
    public record CreateTopicRequest(
            @NotBlank @Size(max = 120) @Pattern(regexp = "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$") String name,
            @Min(1) @Max(12) int partitions,
            @Min(1) @Max(3) Short replicationFactor,
            @Min(1) @Max(3) Integer minInsyncReplicas,
            @Min(60000) Long retentionMs,
            @Pattern(regexp = "delete|compact|compact,delete") String cleanupPolicy) {
    }

    public record TopicSummary(String name, boolean internal, boolean protectedTopic) {
    }

    public record PartitionInfo(int partition, Integer leader, List<Integer> replicas, List<Integer> isr) {
    }

    public record TopicDetails(String name, boolean internal, boolean protectedTopic, int partitionCount,
            int replicationFactor, List<PartitionInfo> partitions, Map<String, String> configs) {
    }

    public record ConsumerGroupSummary(String groupId, String state) {
    }

    public record PartitionOffset(String topic, int partition, long committedOffset, long endOffset, long lag) {
    }

    public record ConsumerGroupDetails(String groupId, String state, int members, long totalLag,
            List<PartitionOffset> offsets) {
    }
}
