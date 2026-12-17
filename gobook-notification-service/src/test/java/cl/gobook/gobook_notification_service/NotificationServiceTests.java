package cl.gobook.gobook_notification_service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_notification_service.dto.NotificationEvent;
import cl.gobook.gobook_notification_service.listener.NotificationListener;
import cl.gobook.gobook_notification_service.service.NotificationDispatcher;
import cl.gobook.gobook_notification_service.service.NotificationDispatcher.InvalidNotificationException;
import cl.gobook.gobook_notification_service.support.DeliveryFailureHandler;
import tools.jackson.databind.json.JsonMapper;

/** Consumidor y lógica de notificaciones: ACK, DLQ, reintento e idempotencia (sin broker). */
class NotificationServiceTests {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private NotificationDispatcher dispatcher;
    private DeliveryFailureHandler failureHandler;
    private NotificationListener listener;
    private Channel channel;

    @BeforeEach
    void setUp() {
        dispatcher = new NotificationDispatcher();
        failureHandler = mock(DeliveryFailureHandler.class);
        channel = mock(Channel.class);
        listener = new NotificationListener(jsonMapper, dispatcher, failureHandler);
    }

    private static NotificationEvent event(String type) {
        return new NotificationEvent(UUID.randomUUID(), type, UUID.randomUUID(), UUID.randomUUID(), Instant.now());
    }

    private Message json(Object payload) {
        return MessageBuilder.withBody(jsonMapper.writeValueAsBytes(payload))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
    }

    @Test
    void validEventIsDeliveredAndAcked() {
        Message message = json(event("REPORT_COMPLETED"));
        listener.onMessage(message, channel);
        verify(failureHandler).ack(channel, message);
        verify(failureHandler, never()).deadLetter(any(), any(), anyString());
    }

    @Test
    void duplicateEventIdIsDeliveredOnlyOnce() {
        NotificationEvent event = event("REPORT_FAILED");
        assertThat(dispatcher.dispatch(event)).isEqualTo(NotificationDispatcher.Result.DELIVERED);
        assertThat(dispatcher.dispatch(event)).isEqualTo(NotificationDispatcher.Result.DUPLICATE);
    }

    @Test
    void unsupportedTypeOrMalformedJsonGoesToDeadLetterQueue() {
        Message unsupported = json(event("UNKNOWN"));
        listener.onMessage(unsupported, channel);
        verify(failureHandler).deadLetter(eq(channel), eq(unsupported), anyString());

        Message malformed = MessageBuilder.withBody("{oops".getBytes())
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
        listener.onMessage(malformed, channel);
        verify(failureHandler).deadLetter(eq(channel), eq(malformed), anyString());

        Message wrongType = MessageBuilder.withBody("{}".getBytes()).setContentType("text/plain").build();
        listener.onMessage(wrongType, channel);
        verify(failureHandler).deadLetter(eq(channel), eq(wrongType), anyString());
        verify(failureHandler, never()).ack(any(), any());
    }

    @Test
    void transientFailureIsRetried() {
        NotificationDispatcher failing = mock(NotificationDispatcher.class);
        org.mockito.Mockito.when(failing.dispatch(any())).thenThrow(new IllegalStateException("smtp down"));
        NotificationListener failingListener = new NotificationListener(jsonMapper, failing, failureHandler);
        Message message = json(event("REPORT_COMPLETED"));

        failingListener.onMessage(message, channel);

        verify(failureHandler).retryOrDeadLetter(eq(channel), eq(message), anyString());
        verify(failureHandler, never()).ack(any(), any());
    }

    @Test
    void incompleteEventIsInvalid() {
        assertThatThrownBy(() -> dispatcher.dispatch(
                new NotificationEvent(null, "REPORT_COMPLETED", null, null, Instant.now())))
                .isInstanceOf(InvalidNotificationException.class);
    }
}
