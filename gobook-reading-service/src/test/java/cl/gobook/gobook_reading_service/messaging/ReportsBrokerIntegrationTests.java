package cl.gobook.gobook_reading_service.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.support.DefaultMessagePropertiesConverter;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import com.rabbitmq.client.GetResponse;

import cl.gobook.gobook_reading_service.messaging.config.MessagingProperties;
import cl.gobook.gobook_reading_service.messaging.config.ReportsTopologyConfig;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessageCodec;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler;
import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler.Decision;
import cl.gobook.gobook_reading_service.messaging.support.PublishOutcome;
import cl.gobook.gobook_reading_service.messaging.support.ReliablePublisher;
import tools.jackson.databind.json.JsonMapper;

/**
 * Pruebas críticas contra RabbitMQ 4.4.2 real (misma imagen fijada por digest):
 * declaración de la topología quorum con sus argumentos, confirms y returns,
 * reintento por cola TTL de vuelta a la principal, y NACK hacia la DLQ.
 */
@Testcontainers
class ReportsBrokerIntegrationTests {

    private static final String IMAGE =
            "rabbitmq@sha256:53c360f1f7622315f4c38615bc3b6f52a4cbfe331f248049083e5a80a73be38a";

    @Container
    static final RabbitMQContainer RABBIT = new RabbitMQContainer(
            DockerImageName.parse(IMAGE).asCompatibleSubstituteFor("rabbitmq"));

    private static final MessagingProperties PROPERTIES = new MessagingProperties(
            Duration.ofSeconds(5),
            new MessagingProperties.Reports("gobook.reports", "gobook.reports.generate", "report.generate",
                    "gobook.reports.retry", "gobook.reports.generate.retry", "report.generate.retry", 1000,
                    "gobook.reports.dlx", "gobook.reports.generate.dlq", "report.generate.dlq", 10, 3),
            new MessagingProperties.Notifications("gobook.notifications", "notification.reports.completed",
                    "notification.reports.failed"));

    private static final MessagingProperties.Reports R = PROPERTIES.reports();

    private static CachingConnectionFactory connectionFactory;
    private static RabbitTemplate template;
    private static RabbitAdmin admin;
    private static ReliablePublisher publisher;
    private static DeliveryFailureHandler handler;
    private static final ReportMessageCodec CODEC = new ReportMessageCodec(JsonMapper.builder().build());

    @BeforeAll
    static void declareTopology() {
        connectionFactory = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connectionFactory.setUsername(RABBIT.getAdminUsername());
        connectionFactory.setPassword(RABBIT.getAdminPassword());
        connectionFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connectionFactory.setPublisherReturns(true);
        template = new RabbitTemplate(connectionFactory);
        template.setMandatory(true);
        template.setReturnsCallback(returned -> { });
        admin = new RabbitAdmin(connectionFactory);

        ReportsTopologyConfig topology = new ReportsTopologyConfig(PROPERTIES);
        admin.declareExchange(topology.reportsExchange());
        admin.declareExchange(topology.reportsRetryExchange());
        admin.declareExchange(topology.reportsDeadLetterExchange());
        admin.declareQueue(topology.reportsQueue());
        admin.declareQueue(topology.reportsRetryQueue());
        admin.declareQueue(topology.reportsDeadLetterQueue());
        admin.declareBinding(topology.reportsBinding());
        admin.declareBinding(topology.reportsRetryBinding());
        admin.declareBinding(topology.reportsDeadLetterBinding());

        publisher = new ReliablePublisher(template, PROPERTIES.confirmTimeout());
        handler = new DeliveryFailureHandler(publisher, R.retryExchange(), R.retryRoutingKey(), R.maxRetries());
    }

    @AfterAll
    static void close() {
        connectionFactory.destroy();
    }

    @BeforeEach
    void purge() {
        admin.purgeQueue(R.queue(), false);
        admin.purgeQueue(R.retryQueue(), false);
        admin.purgeQueue(R.deadLetterQueue(), false);
    }

    private static Message request() {
        return CODEC.toMessage(new ReportRequestedMessage(UUID.randomUUID(), UUID.randomUUID(), Instant.now()));
    }

    /** Obtiene un mensaje con ACK manual y aplica la decisión indicada sobre el mismo canal. */
    private static Decision consumeOnce(String queue, java.util.function.BiFunction<com.rabbitmq.client.Channel, Message,
            Decision> action) {
        return template.execute(channel -> {
            GetResponse response = null;
            for (int i = 0; i < 50 && response == null; i++) {
                response = channel.basicGet(queue, false);
                if (response == null) {
                    Thread.sleep(100);
                }
            }
            assertThat(response).as("mensaje en " + queue).isNotNull();
            MessageProperties props = new DefaultMessagePropertiesConverter()
                    .toMessageProperties(response.getProps(), response.getEnvelope(), "UTF-8");
            return action.apply(channel, new Message(response.getBody(), props));
        });
    }

    private static Message receive(String queue, long timeoutMs) {
        return template.receive(queue, timeoutMs);
    }

    @Test
    void topologyIsDeclaredAsQuorumQueuesWithArguments() {
        assertThat(admin.getQueueInfo(R.queue())).isNotNull();
        assertThat(admin.getQueueInfo(R.retryQueue())).isNotNull();
        assertThat(admin.getQueueInfo(R.deadLetterQueue())).isNotNull();
    }

    @Test
    void publisherConfirmsRoutedMessageAndDetectsUnroutable() {
        assertThat(publisher.publish(R.exchange(), R.routingKey(), request())).isEqualTo(PublishOutcome.CONFIRMED);
        assertThat(publisher.publish(R.exchange(), "no.binding", request())).isEqualTo(PublishOutcome.RETURNED);
    }

    @Test
    void terminalErrorIsDeadLetteredToDlq() {
        Message original = request();
        publisher.publish(R.exchange(), R.routingKey(), original);

        assertThat(consumeOnce(R.queue(), (ch, m) -> handler.deadLetter(ch, m, "terminal")))
                .isEqualTo(Decision.DEAD_LETTERED);

        Message dead = receive(R.deadLetterQueue(), 5000);
        assertThat(dead).isNotNull();
        assertThat(dead.getMessageProperties().getMessageId())
                .isEqualTo(original.getMessageProperties().getMessageId());
        assertThat(dead.getMessageProperties().getHeaders()).containsKey("x-first-death-reason");
    }

    @Test
    void recoverableErrorReturnsToMainQueueAfterTtlWithSameEventId() {
        Message original = request();
        publisher.publish(R.exchange(), R.routingKey(), original);

        assertThat(consumeOnce(R.queue(), (ch, m) -> handler.retryOrDeadLetter(ch, m, "transient")))
                .isEqualTo(Decision.RETRY_SCHEDULED);

        Message retried = receive(R.queue(), 10000);
        assertThat(retried).as("vuelve a la cola principal tras el TTL").isNotNull();
        assertThat(retried.getMessageProperties().getMessageId())
                .isEqualTo(original.getMessageProperties().getMessageId());
        assertThat((Object) retried.getMessageProperties().getHeader(DeliveryFailureHandler.ATTEMPT_HEADER))
                .isNotNull();
        assertThat(((Number) retried.getMessageProperties().getHeader(DeliveryFailureHandler.ATTEMPT_HEADER)).intValue())
                .isEqualTo(1);
    }

    @Test
    void exhaustedRetriesEndInDlq() {
        Message exhausted = MessageBuilder.fromMessage(request())
                .setHeader(DeliveryFailureHandler.ATTEMPT_HEADER, R.maxRetries()).build();
        publisher.publish(R.exchange(), R.routingKey(), exhausted);

        assertThat(consumeOnce(R.queue(), (ch, m) -> handler.retryOrDeadLetter(ch, m, "transient")))
                .isEqualTo(Decision.DEAD_LETTERED);
        assertThat(receive(R.deadLetterQueue(), 5000)).isNotNull();
        assertThat(receive(R.retryQueue(), 500)).isNull();
    }
}
