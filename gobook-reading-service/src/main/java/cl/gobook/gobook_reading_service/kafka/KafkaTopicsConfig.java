package cl.gobook.gobook_reading_service.kafka;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.config.TopicConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.config.TopicBuilder;

/**
 * Tópicos de negocio declarados por su dueño (KafkaAdmin los crea si no existen;
 * la creación automática del broker está desactivada). Particiones, replicación,
 * min.insync.replicas, retención y cleanup.policy provienen de la configuración.
 */
@Configuration
@Profile("kafka")
@EnableConfigurationProperties(KafkaTopicsProperties.class)
public class KafkaTopicsConfig {

    @Bean
    public NewTopic readingEventsTopic(KafkaTopicsProperties properties) {
        return topic(properties.readingEvents());
    }

    @Bean
    public NewTopic reviewEventsTopic(KafkaTopicsProperties properties) {
        return topic(properties.reviewEvents());
    }

    static NewTopic topic(KafkaTopicsProperties.Topic t) {
        return TopicBuilder.name(t.name())
                .partitions(t.partitions())
                .replicas(t.replicas())
                .config(TopicConfig.MIN_IN_SYNC_REPLICAS_CONFIG, String.valueOf(t.minInsyncReplicas()))
                .config(TopicConfig.RETENTION_MS_CONFIG, String.valueOf(t.retentionMs()))
                .config(TopicConfig.CLEANUP_POLICY_CONFIG, t.cleanupPolicy())
                .build();
    }
}
