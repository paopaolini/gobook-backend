package cl.gobook.gobook_kafka_admin_service.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.condition.EmbeddedKafkaCondition;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.KafkaTestUtils;

import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.ConsumerGroupDetails;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.CreateTopicRequest;
import cl.gobook.gobook_kafka_admin_service.dto.KafkaAdminDtos.TopicDetails;

/**
 * Servicio contra un broker embebido (KRaft, 1 nodo, en memoria). Sin contexto Spring (más liviano).
 * Se usa 1 nodo porque el quórum KRaft embebido de 3 nodos resultó inestable en el arnés de pruebas
 * (fatalFaultHandler en el hilo raft). RF 3 / min ISR 2 se verifican contra el clúster Docker real
 * de 3 brokers. Solo se crean y eliminan recursos de demostración gobook.demo.*.
 */
@EmbeddedKafka(count = 1, partitions = 3, topics = {"gobook.reading.events", "gobook.reading.events.dlt"})
class KafkaAdminIntegrationTests {

    private static Admin admin;
    private static KafkaAdminService service;

    @BeforeAll
    static void setUp() {
        EmbeddedKafkaBroker broker = EmbeddedKafkaCondition.getBroker();
        admin = Admin.create(Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, broker.getBrokersAsString()));
        service = new KafkaAdminService(admin, new TopicPolicy(TopicPolicyTests.PROPERTIES), TopicPolicyTests.PROPERTIES);
    }

    @AfterAll
    static void tearDown() {
        admin.close();
    }

    private static String code(Runnable action) {
        try {
            action.run();
            return "OK";
        } catch (ApiException e) {
            return e.status().value() + " " + e.code();
        }
    }

    @Test
    void createsTopicAndRejectsInvalidOrDuplicateRequests() {
        // Valores por defecto (RF 3, min ISR 2) pensados para el clúster de 3 brokers: aquí hay 1.
        assertThat(code(() -> service.createTopic("actor",
                new CreateTopicRequest("gobook.demo.default-rf", 3, null, null, null, null))))
                .isEqualTo("400 REPLICATION_EXCEEDS_BROKERS");

        TopicDetails created = service.createTopic("actor",
                new CreateTopicRequest("gobook.demo.created", 3, (short) 1, 1, 86400000L, "delete"));
        assertThat(created.partitionCount()).isEqualTo(3);
        assertThat(created.replicationFactor()).isEqualTo(1);
        assertThat(created.partitions()).allSatisfy(p -> assertThat(p.isr()).hasSize(1));
        assertThat(created.configs()).containsEntry("min.insync.replicas", "1")
                .containsEntry("retention.ms", "86400000").containsEntry("cleanup.policy", "delete");

        assertThat(code(() -> service.createTopic("actor",
                new CreateTopicRequest("gobook.demo.created", 3, (short) 1, 1, null, null))))
                .isEqualTo("409 ALREADY_EXISTS");
        assertThat(code(() -> service.createTopic("actor",
                new CreateTopicRequest("gobook.reading.events", 3, null, null, null, null))))
                .isEqualTo("403 PROTECTED_TOPIC");
        assertThat(service.listTopics()).anySatisfy(t -> {
            assertThat(t.name()).isEqualTo("gobook.reading.events");
            assertThat(t.protectedTopic()).isTrue();
        });
        assertThat(code(() -> service.describeTopic("gobook.demo.missing"))).isEqualTo("404 NOT_FOUND");
    }

    @Test
    void protectedTopicsCannotBeDeleted() {
        assertThat(code(() -> service.deleteTopic("actor", "gobook.reading.events"))).isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> service.deleteTopic("actor", "gobook.reading.events.dlt")))
                .isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> service.deleteTopic("actor", "__consumer_offsets"))).isEqualTo("403 PROTECTED_TOPIC");
        assertThat(code(() -> service.deleteTopic("actor", "gobook.demo.missing"))).isEqualTo("404 NOT_FOUND");
    }

    @Test
    void reportsGroupOffsetsAndLagAndOnlyDeletesTopicsWithoutActiveConsumers() throws Exception {
        String topic = "gobook.demo.offsets";
        String group = "gobook-demo-group";
        service.createTopic("actor", new CreateTopicRequest(topic, 1, (short) 1, 1, null, null));
        EmbeddedKafkaBroker broker = EmbeddedKafkaCondition.getBroker();

        try (Producer<String, String> producer = new DefaultKafkaProducerFactory<>(
                KafkaTestUtils.producerProps(broker.getBrokersAsString()), new StringSerializer(),
                new StringSerializer()).createProducer()) {
            for (int i = 0; i < 5; i++) {
                producer.send(new ProducerRecord<>(topic, "k", "v" + i)).get();
            }

            Map<String, Object> props = KafkaTestUtils.consumerProps(broker, group, false);
            props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
            try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(props,
                    new StringDeserializer(), new StringDeserializer()).createConsumer()) {
                consumer.subscribe(List.of(topic));
                int read = 0;
                for (int i = 0; i < 50 && read < 5; i++) {
                    read += consumer.poll(Duration.ofMillis(200)).count();
                }
                consumer.commitSync();
                producer.send(new ProducerRecord<>(topic, "k", "pending-1")).get();
                producer.send(new ProducerRecord<>(topic, "k", "pending-2")).get();

                ConsumerGroupDetails details = service.describeConsumerGroup(group);
                assertThat(details.members()).isEqualTo(1);
                assertThat(details.offsets()).singleElement().satisfies(o -> {
                    assertThat(o.committedOffset()).isEqualTo(5);
                    assertThat(o.endOffset()).isEqualTo(7);
                    assertThat(o.lag()).isEqualTo(2);
                });
                assertThat(service.listConsumerGroups()).anyMatch(g -> g.groupId().equals(group));

                // Consumidor activo asignado: eliminación rechazada.
                assertThat(code(() -> service.deleteTopic("actor", topic))).isEqualTo("409 TOPIC_IN_USE");
            }
        }
        // Sin consumidores activos: eliminación permitida.
        service.deleteTopic("actor", topic);
        assertThat(code(() -> service.describeConsumerGroup("gobook-demo-unknown"))).isEqualTo("404 NOT_FOUND");
    }
}
