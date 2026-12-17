package cl.gobook.gobook_kafka_admin_service.service;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.ConsumerGroupDescription;
import org.apache.kafka.clients.admin.ListTopicsOptions;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.GroupState;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.config.TopicConfig;
import org.apache.kafka.common.errors.AuthorizationException;
import org.apache.kafka.common.errors.GroupIdNotFoundException;
import org.apache.kafka.common.errors.InvalidConfigurationException;
import org.apache.kafka.common.errors.InvalidPartitionsException;
import org.apache.kafka.common.errors.InvalidReplicationFactorException;
import org.apache.kafka.common.errors.PolicyViolationException;
import org.apache.kafka.common.errors.TopicExistsException;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import cl.gobook.gobook_kafka_admin_service.config.KafkaAdminProperties;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupSummary;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.CreateTopicRequest;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.PartitionInfo;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.PartitionOffset;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicSummary;

/**
 * Operaciones de administración sobre el clúster Kafka (Admin API).
 * Toda operación de escritura pasa por TopicPolicy y queda auditada con el
 * sub del token (nunca el token). Los errores del broker se traducen a HTTP
 * sin exponer detalles internos.
 */
@Service
public class KafkaAdminService {

    private static final Logger audit = LoggerFactory.getLogger("gobook.audit.kafka");
    private static final int METADATA_ATTEMPTS = 25;
    private static final long METADATA_RETRY_MS = 200;
    private static final java.util.regex.Pattern GROUP_ID = java.util.regex.Pattern.compile("[A-Za-z0-9._-]{1,249}");
    private static final List<String> REPORTED_CONFIGS = List.of(TopicConfig.CLEANUP_POLICY_CONFIG,
            TopicConfig.RETENTION_MS_CONFIG, TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG);

    private final Admin admin;
    private final TopicPolicy policy;
    private final KafkaAdminProperties properties;

    public KafkaAdminService(Admin admin, TopicPolicy policy, KafkaAdminProperties properties) {
        this.admin = admin;
        this.policy = policy;
        this.properties = properties;
    }

    // ---------------------------------------------------------------- tópicos

    public List<TopicSummary> listTopics() {
        Set<String> names = await(admin.listTopics(new ListTopicsOptions().listInternal(true)).names());
        return names.stream().sorted()
                .map(n -> new TopicSummary(n, policy.isInternal(n), policy.isProtected(n)))
                .toList();
    }

    public TopicDetails createTopic(String actor, CreateTopicRequest request) {
        policy.requireManageable(request.name());
        short replication = request.replicationFactor() != null ? request.replicationFactor()
                : properties.defaultReplicationFactor();
        int minIsr = request.minInsyncReplicas() != null ? request.minInsyncReplicas()
                : Math.min(properties.defaultMinInsyncReplicas(), replication);
        int brokers = await(admin.describeCluster().nodes()).size();
        policy.requireConsistent(request.partitions(), replication, minIsr, request.retentionMs(), brokers);

        Map<String, String> configs = new HashMap<>();
        configs.put(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(minIsr));
        if (request.retentionMs() != null) {
            configs.put(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(request.retentionMs()));
        }
        if (request.cleanupPolicy() != null) {
            configs.put(TopicConfig.CLEANUP_POLICY_CONFIG, request.cleanupPolicy());
        }
        NewTopic topic = new NewTopic(request.name(), request.partitions(), replication).configs(configs);
        await(admin.createTopics(List.of(topic)).all());
        audit.info("CREATE_TOPIC actor={} topic={} partitions={} replicationFactor={} minIsr={}",
                actor, request.name(), request.partitions(), replication, minIsr);
        return describeAfterCreate(request.name());
    }

    /**
     * Tras createTopics los metadatos se propagan de forma asíncrona entre brokers:
     * una consulta inmediata puede responder UnknownTopicOrPartition. Reintento acotado.
     */
    private TopicDetails describeAfterCreate(String name) {
        for (int attempt = 1;; attempt++) {
            try {
                return describeTopic(name);
            } catch (ApiException e) {
                if (e.status() != HttpStatus.NOT_FOUND || attempt >= METADATA_ATTEMPTS) {
                    throw e;
                }
                try {
                    Thread.sleep(METADATA_RETRY_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    public TopicDetails describeTopic(String name) {
        policy.requireReadableName(name);
        TopicDescription description = await(admin.describeTopics(List.of(name)).allTopicNames()).get(name);
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        Config config = await(admin.describeConfigs(List.of(resource)).all()).get(resource);

        Map<String, String> configs = new LinkedHashMap<>();
        for (String key : REPORTED_CONFIGS) {
            ConfigEntry entry = config == null ? null : config.get(key);
            if (entry != null) {
                configs.put(key, entry.value());
            }
        }
        List<PartitionInfo> partitions = description.partitions().stream()
                .map(p -> new PartitionInfo(p.partition(), p.leader() == null ? null : p.leader().id(),
                        p.replicas().stream().map(Node::id).toList(), p.isr().stream().map(Node::id).toList()))
                .toList();
        int replicationFactor = partitions.isEmpty() ? 0 : partitions.get(0).replicas().size();
        return new TopicDetails(name, description.isInternal(), policy.isProtected(name), partitions.size(),
                replicationFactor, partitions, configs);
    }

    /**
     * Eliminación controlada: solo tópicos administrables (no protegidos), existentes
     * y sin consumidores activos asignados. La comprobación previa no es atómica
     * (un consumidor puede unirse entre la comprobación y el borrado): limitación documentada.
     */
    public void deleteTopic(String actor, String name) {
        policy.requireManageable(name);
        await(admin.describeTopics(List.of(name)).allTopicNames());
        List<String> consumers = groupsConsumingTopic(name);
        if (!consumers.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "TOPIC_IN_USE",
                    "Topic has active consumer groups: " + String.join(",", consumers));
        }
        await(admin.deleteTopics(List.of(name)).all());
        audit.info("DELETE_TOPIC actor={} topic={}", actor, name);
    }

    private List<String> groupsConsumingTopic(String topic) {
        List<String> groupIds = await(admin.listConsumerGroups().all()).stream()
                .map(g -> g.groupId()).toList();
        if (groupIds.isEmpty()) {
            return List.of();
        }
        return await(admin.describeConsumerGroups(groupIds).all()).values().stream()
                .filter(g -> g.members().stream().anyMatch(m -> m.assignment().topicPartitions().stream()
                        .anyMatch(tp -> tp.topic().equals(topic))))
                .map(ConsumerGroupDescription::groupId)
                .sorted()
                .toList();
    }

    // ------------------------------------------------------ grupos de consumidores

    public List<ConsumerGroupSummary> listConsumerGroups() {
        return await(admin.listConsumerGroups().all()).stream()
                .map(g -> new ConsumerGroupSummary(g.groupId(),
                        g.groupState().map(GroupState::toString).orElse("UNKNOWN")))
                .sorted(Comparator.comparing(ConsumerGroupSummary::groupId))
                .toList();
    }

    /** Offsets confirmados por partición, último offset del log y lag (end - committed). */
    public ConsumerGroupDetails describeConsumerGroup(String groupId) {
        if (groupId == null || !GROUP_ID.matcher(groupId).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_NAME", "Invalid consumer group id.");
        }
        ConsumerGroupDescription description = await(admin.describeConsumerGroups(List.of(groupId)).all())
                .get(groupId);
        if (description == null || description.groupState() == GroupState.DEAD) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Consumer group not found.");
        }
        Map<TopicPartition, OffsetAndMetadata> committed = new HashMap<>();
        await(admin.listConsumerGroupOffsets(groupId).partitionsToOffsetAndMetadata())
                .forEach((tp, offset) -> {
                    if (offset != null) {
                        committed.put(tp, offset);
                    }
                });

        Map<TopicPartition, Long> ends = new HashMap<>();
        if (!committed.isEmpty()) {
            Map<TopicPartition, OffsetSpec> request = new HashMap<>();
            committed.keySet().forEach(tp -> request.put(tp, OffsetSpec.latest()));
            await(admin.listOffsets(request).all()).forEach((tp, info) -> ends.put(tp, info.offset()));
        }
        List<PartitionOffset> offsets = committed.entrySet().stream()
                .map(e -> {
                    long end = ends.getOrDefault(e.getKey(), e.getValue().offset());
                    long current = e.getValue().offset();
                    return new PartitionOffset(e.getKey().topic(), e.getKey().partition(), current, end,
                            Math.max(0, end - current));
                })
                .sorted(Comparator.comparing(PartitionOffset::topic).thenComparingInt(PartitionOffset::partition))
                .toList();
        return new ConsumerGroupDetails(groupId, description.groupState().toString(), description.members().size(),
                offsets.stream().mapToLong(PartitionOffset::lag).sum(), offsets);
    }

    // ------------------------------------------------------------ utilidades

    private <T> T await(KafkaFuture<T> future) {
        try {
            return future.get(properties.requestTimeoutMs() * 2L, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "KAFKA_UNAVAILABLE", "Operation interrupted.");
        } catch (TimeoutException e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "KAFKA_UNAVAILABLE", "Kafka did not respond.");
        } catch (ExecutionException e) {
            throw translate(e.getCause());
        }
    }

    static ApiException translate(Throwable cause) {
        if (cause instanceof TopicExistsException) {
            return new ApiException(HttpStatus.CONFLICT, "ALREADY_EXISTS", "Topic already exists.");
        }
        if (cause instanceof UnknownTopicOrPartitionException || cause instanceof GroupIdNotFoundException) {
            return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Resource not found.");
        }
        if (cause instanceof InvalidReplicationFactorException || cause instanceof InvalidPartitionsException
                || cause instanceof InvalidConfigurationException || cause instanceof PolicyViolationException) {
            return new ApiException(HttpStatus.BAD_REQUEST, "REJECTED_BY_BROKER", "Request rejected by Kafka.");
        }
        if (cause instanceof AuthorizationException) {
            return new ApiException(HttpStatus.FORBIDDEN, "BROKER_FORBIDDEN", "Operation not permitted by Kafka.");
        }
        if (cause instanceof org.apache.kafka.common.errors.TimeoutException) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "KAFKA_UNAVAILABLE", "Kafka did not respond.");
        }
        return new ApiException(HttpStatus.BAD_GATEWAY, "KAFKA_ERROR", "Kafka operation failed.");
    }
}
