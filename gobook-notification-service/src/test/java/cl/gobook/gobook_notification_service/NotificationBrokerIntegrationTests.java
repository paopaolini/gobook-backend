package cl.gobook.gobook_notification_service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.rabbitmq.RabbitMQContainer;
import org.testcontainers.utility.DockerImageName;

import cl.gobook.gobook_notification_service.dto.NotificationEvent;
import tools.jackson.databind.json.JsonMapper;

/**
 * Servicio completo contra RabbitMQ 4.4.2 real (misma imagen fijada por digest):
 * la topología se declara al arrancar, el consumidor confirma un evento válido
 * y un evento no admitido termina en la DLQ, registrado en los logs.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(properties = {
        "spring.rabbitmq.virtual-host=/",
        "gobook.messaging.notifications.retry-ttl-ms=1000"
})
class NotificationBrokerIntegrationTests {

    @Container
    @ServiceConnection
    static final RabbitMQContainer RABBIT = new RabbitMQContainer(DockerImageName
            .parse("rabbitmq@sha256:53c360f1f7622315f4c38615bc3b6f52a4cbfe331f248049083e5a80a73be38a")
            .asCompatibleSubstituteFor("rabbitmq"));

    @Autowired
    private RabbitTemplate rabbitTemplate;

    @Autowired
    private RabbitAdmin rabbitAdmin;

    @Autowired
    private JsonMapper jsonMapper;

    private void publish(String routingKey, NotificationEvent event) {
        rabbitTemplate.send("gobook.notifications", routingKey, MessageBuilder
                .withBody(jsonMapper.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setMessageId(event.eventId().toString())
                .build());
    }

    private static void await(Supplier<Boolean> condition) throws InterruptedException {
        for (int i = 0; i < 100 && !condition.get(); i++) {
            Thread.sleep(100);
        }
        assertThat(condition.get()).isTrue();
    }

    @Test
    void topologyIsDeclaredOnStartup() {
        assertThat(rabbitAdmin.getQueueInfo("gobook.notifications.dispatch")).isNotNull();
        assertThat(rabbitAdmin.getQueueInfo("gobook.notifications.dispatch.retry")).isNotNull();
        assertThat(rabbitAdmin.getQueueInfo("gobook.notifications.dispatch.dlq")).isNotNull();
    }

    @Test
    void validEventIsConsumedAndAcked(CapturedOutput output) throws InterruptedException {
        NotificationEvent event = new NotificationEvent(UUID.randomUUID(), "REPORT_COMPLETED", UUID.randomUUID(),
                UUID.randomUUID(), Instant.now());
        publish("notification.reports.completed", event);

        await(() -> output.getOut().contains("Notificación entregada (simulada)")
                && output.getOut().contains(event.eventId().toString()));
        assertThat(output.getOut()).doesNotContain(event.recipientId().toString());
    }

    @Test
    void unsupportedEventEndsInDeadLetterQueue(CapturedOutput output) throws InterruptedException {
        NotificationEvent event = new NotificationEvent(UUID.randomUUID(), "UNKNOWN", UUID.randomUUID(),
                UUID.randomUUID(), Instant.now());
        publish("notification.reports.unknown", event);

        await(() -> output.getOut().contains("DLQ notificaciones: messageId=" + event.eventId()));
    }
}
