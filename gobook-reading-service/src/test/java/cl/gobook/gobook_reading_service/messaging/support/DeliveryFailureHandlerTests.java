package cl.gobook.gobook_reading_service.messaging.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler.Decision;

/** Rutas diferenciadas de ACK, reintento, requeue y DLQ (sin broker). */
class DeliveryFailureHandlerTests {

    private static final long TAG = 42L;

    private ReliablePublisher publisher;
    private Channel channel;
    private DeliveryFailureHandler handler;

    @BeforeEach
    void setUp() {
        publisher = mock(ReliablePublisher.class);
        channel = mock(Channel.class);
        when(channel.isOpen()).thenReturn(true);
        handler = new DeliveryFailureHandler(publisher, "retry.exchange", "retry.key", 3);
    }

    private static Message message(Object attempt) {
        MessageBuilder builder = (MessageBuilder) MessageBuilder.withBody("{}".getBytes())
                .setMessageId("event-1")
                .setDeliveryTag(TAG)
                .setHeader("x-death", "broker-header");
        if (attempt != null) {
            builder.setHeader(DeliveryFailureHandler.ATTEMPT_HEADER, attempt);
        }
        return builder.build();
    }

    @Test
    void ackConfirmsSingleDelivery() throws IOException {
        assertThat(handler.ack(channel, message(null))).isEqualTo(Decision.ACKED);
        verify(channel).basicAck(TAG, false);
    }

    @Test
    void deadLetterNacksWithoutRequeue() throws IOException {
        assertThat(handler.deadLetter(channel, message(null), "terminal")).isEqualTo(Decision.DEAD_LETTERED);
        verify(channel).basicNack(TAG, false, false);
    }

    @Test
    void recoverableErrorIsRepublishedWithNextAttemptAndThenAcked() throws IOException {
        when(publisher.publish(eq("retry.exchange"), eq("retry.key"), any())).thenReturn(PublishOutcome.CONFIRMED);

        assertThat(handler.retryOrDeadLetter(channel, message(1), "db")).isEqualTo(Decision.RETRY_SCHEDULED);

        ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        verify(publisher).publish(eq("retry.exchange"), eq("retry.key"), sent.capture());
        assertThat(sent.getValue().getMessageProperties().getMessageId()).isEqualTo("event-1");
        assertThat((Integer) sent.getValue().getMessageProperties().getHeader(DeliveryFailureHandler.ATTEMPT_HEADER))
                .isEqualTo(2);
        assertThat(sent.getValue().getMessageProperties().getHeaders()).doesNotContainKey("x-death");
        verify(channel).basicAck(TAG, false);
    }

    @Test
    void missingAttemptHeaderMeansFirstAttempt() {
        when(publisher.publish(any(), any(), any())).thenReturn(PublishOutcome.CONFIRMED);
        handler.retryOrDeadLetter(channel, message(null), "db");
        ArgumentCaptor<Message> sent = ArgumentCaptor.forClass(Message.class);
        verify(publisher).publish(any(), any(), sent.capture());
        assertThat((Integer) sent.getValue().getMessageProperties().getHeader(DeliveryFailureHandler.ATTEMPT_HEADER))
                .isEqualTo(1);
    }

    @Test
    void exhaustedRetriesGoToDeadLetterQueue() throws IOException {
        assertThat(handler.retryOrDeadLetter(channel, message(3), "db")).isEqualTo(Decision.DEAD_LETTERED);
        verify(publisher, never()).publish(any(), any(), any());
        verify(channel).basicNack(TAG, false, false);
    }

    @Test
    void invalidAttemptHeaderGoesToDeadLetterQueue() throws IOException {
        assertThat(handler.retryOrDeadLetter(channel, message("tres"), "db")).isEqualTo(Decision.DEAD_LETTERED);
        assertThat(handler.retryOrDeadLetter(channel, message(-1), "db")).isEqualTo(Decision.DEAD_LETTERED);
        verify(publisher, never()).publish(any(), any(), any());
    }

    @Test
    void unconfirmedRepublishRequeuesOriginalInsteadOfAcking() throws IOException {
        for (PublishOutcome outcome : new PublishOutcome[] {
                PublishOutcome.NACKED, PublishOutcome.RETURNED, PublishOutcome.TIMEOUT, PublishOutcome.ERROR }) {
            Channel ch = mock(Channel.class);
            when(ch.isOpen()).thenReturn(true);
            when(publisher.publish(any(), any(), any())).thenReturn(outcome);

            assertThat(handler.retryOrDeadLetter(ch, message(0), "db")).isEqualTo(Decision.REQUEUED);
            verify(ch).basicNack(TAG, false, true);
            verify(ch, never()).basicAck(anyLong(), anyBoolean());
        }
    }

    @Test
    void closedChannelIsNeverAckedOrNacked() throws IOException {
        when(channel.isOpen()).thenReturn(false);

        assertThat(handler.ack(channel, message(null))).isEqualTo(Decision.CHANNEL_CLOSED);
        assertThat(handler.deadLetter(channel, message(null), "x")).isEqualTo(Decision.CHANNEL_CLOSED);
        assertThat(handler.retryOrDeadLetter(channel, message(0), "x")).isEqualTo(Decision.CHANNEL_CLOSED);

        verify(channel, never()).basicAck(anyLong(), anyBoolean());
        verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
        verify(publisher, never()).publish(any(), any(), any());
    }
}
