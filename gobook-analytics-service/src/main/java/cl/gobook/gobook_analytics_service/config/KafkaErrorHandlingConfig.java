package cl.gobook.gobook_analytics_service.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import org.springframework.util.backoff.FixedBackOff;

import cl.gobook.gobook_analytics_service.service.InvalidEventException;

/**
 * Manejo de errores de los consumidores (EP5):
 * - Errores recuperables: reintentos locales con FixedBackOff y después DLT.
 * - Eventos inválidos (validación) y bytes no deserializables: directo al DLT, sin reintentos.
 * - DLT = <tópico> + sufijo, misma partición; se conserva el registro original y
 *   las cabeceras de diagnóstico (kafka_dlt-*).
 */
@Configuration
@EnableConfigurationProperties(AnalyticsProperties.class)
public class KafkaErrorHandlingConfig {

    @Bean
    public NewTopic readingEventsDeadLetterTopic(AnalyticsProperties p) {
        return deadLetterTopic(p, p.topics().readingEvents());
    }

    @Bean
    public NewTopic reviewEventsDeadLetterTopic(AnalyticsProperties p) {
        return deadLetterTopic(p, p.topics().reviewEvents());
    }

    private static NewTopic deadLetterTopic(AnalyticsProperties p, String topic) {
        return TopicBuilder.name(topic + p.deadLetterSuffix())
                .partitions(p.deadLetterPartitions())
                .replicas(p.deadLetterReplicas())
                .build();
    }

    @Bean
    public DefaultErrorHandler kafkaErrorHandler(ProducerFactory<?, ?> producerFactory, AnalyticsProperties p) {
        Map<String, Object> config = producerFactory.getConfigurationProperties();
        KafkaTemplate<String, byte[]> bytesTemplate = new KafkaTemplate<>(
                new DefaultKafkaProducerFactory<>(config, new StringSerializer(), new ByteArraySerializer()));
        JacksonJsonSerializer<Object> json = new JacksonJsonSerializer<>();
        json.setAddTypeInfo(false);
        KafkaTemplate<String, Object> jsonTemplate = new KafkaTemplate<>(
                new DefaultKafkaProducerFactory<>(config, new StringSerializer(), json));

        Map<Class<?>, KafkaOperations<?, ?>> templates = new LinkedHashMap<>();
        templates.put(byte[].class, bytesTemplate);
        templates.put(Object.class, jsonTemplate);

        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(templates,
                (record, ex) -> new TopicPartition(record.topic() + p.deadLetterSuffix(), record.partition()));
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer,
                new FixedBackOff(p.retryIntervalMs(), p.maxRetries()));
        handler.addNotRetryableExceptions(InvalidEventException.class);
        return handler;
    }
}
