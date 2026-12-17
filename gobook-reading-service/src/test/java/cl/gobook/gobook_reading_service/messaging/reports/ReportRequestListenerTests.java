package cl.gobook.gobook_reading_service.messaging.reports;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.dao.DataAccessResourceFailureException;

import com.rabbitmq.client.Channel;

import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult;
import cl.gobook.gobook_reading_service.dto.ReportDtos.GenerationResult.Outcome;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.DeliveryFailureHandler;
import cl.gobook.gobook_reading_service.messaging.support.TerminalMessageException;
import cl.gobook.gobook_reading_service.service.ReportService;
import tools.jackson.databind.json.JsonMapper;

/** Clasificación de errores del consumidor de informes (sin broker ni BD). */
class ReportRequestListenerTests {

    private final ReportMessageCodec codec = new ReportMessageCodec(JsonMapper.builder().build());
    private ReportService reportService;
    private ReportNotificationPublisher notifications;
    private DeliveryFailureHandler failureHandler;
    private ReportRequestListener listener;
    private Channel channel;

    @BeforeEach
    void setUp() {
        reportService = mock(ReportService.class);
        notifications = mock(ReportNotificationPublisher.class);
        failureHandler = mock(DeliveryFailureHandler.class);
        channel = mock(Channel.class);
        listener = new ReportRequestListener(codec, reportService, notifications, failureHandler);
    }

    private Message validMessage(UUID reportId) {
        return codec.toMessage(new ReportRequestedMessage(UUID.randomUUID(), reportId, Instant.now()));
    }

    private static Message raw(String body, String contentType) {
        return MessageBuilder.withBody(body.getBytes()).setContentType(contentType).build();
    }

    @Test
    void codecRoundTripKeepsEventIdAsMessageId() {
        UUID eventId = UUID.randomUUID();
        UUID reportId = UUID.randomUUID();
        Message message = codec.toMessage(new ReportRequestedMessage(eventId, reportId, Instant.now()));

        assertThat(message.getMessageProperties().getMessageId()).isEqualTo(eventId.toString());
        assertThat(codec.readRequest(message).reportId()).isEqualTo(reportId);
    }

    @Test
    void codecRejectsMalformedOrIncompleteMessagesAsTerminal() {
        assertThatThrownBy(() -> codec.readRequest(raw("{not json", MessageProperties.CONTENT_TYPE_JSON)))
                .isInstanceOf(TerminalMessageException.class);
        assertThatThrownBy(() -> codec.readRequest(raw("{\"eventId\":null}", MessageProperties.CONTENT_TYPE_JSON)))
                .isInstanceOf(TerminalMessageException.class);
        assertThatThrownBy(() -> codec.readRequest(raw("{}", "text/plain")))
                .isInstanceOf(TerminalMessageException.class);
        assertThatThrownBy(() -> codec.readRequest(raw("", MessageProperties.CONTENT_TYPE_JSON)))
                .isInstanceOf(TerminalMessageException.class);
    }

    @Test
    void malformedMessageGoesToDeadLetterQueueWithoutProcessing() {
        Message message = raw("{not json", MessageProperties.CONTENT_TYPE_JSON);
        listener.onMessage(message, channel);
        verify(failureHandler).deadLetter(eq(channel), eq(message), anyString());
        verify(reportService, never()).generate(any());
    }

    @Test
    void completedReportIsNotifiedAndAcked() {
        UUID reportId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(reportService.generate(reportId)).thenReturn(new GenerationResult(Outcome.COMPLETED, reportId, userId));
        Message message = validMessage(reportId);

        listener.onMessage(message, channel);

        verify(notifications).reportCompleted(reportId, userId);
        verify(failureHandler).ack(channel, message);
    }

    @Test
    void duplicateDeliveryIsAckedWithoutNotifyingAgain() {
        UUID reportId = UUID.randomUUID();
        when(reportService.generate(reportId))
                .thenReturn(new GenerationResult(Outcome.ALREADY_PROCESSED, reportId, UUID.randomUUID()));
        Message message = validMessage(reportId);

        listener.onMessage(message, channel);

        verify(failureHandler).ack(channel, message);
        verify(notifications, never()).reportCompleted(any(), any());
    }

    @Test
    void unknownReportIsTerminal() {
        UUID reportId = UUID.randomUUID();
        when(reportService.generate(reportId)).thenReturn(new GenerationResult(Outcome.NOT_FOUND, reportId, null));
        Message message = validMessage(reportId);

        listener.onMessage(message, channel);

        verify(failureHandler).deadLetter(eq(channel), eq(message), anyString());
    }

    @Test
    void transientFailureIsRetried() {
        UUID reportId = UUID.randomUUID();
        when(reportService.generate(reportId)).thenThrow(new DataAccessResourceFailureException("db down"));
        Message message = validMessage(reportId);

        listener.onMessage(message, channel);

        verify(failureHandler).retryOrDeadLetter(eq(channel), eq(message), anyString());
        verify(failureHandler, never()).ack(any(), any());
    }

    @Test
    void notificationEventIdIsDeterministicPerReportAndType() {
        UUID reportId = UUID.randomUUID();
        assertThat(ReportNotificationPublisher.eventIdFor(ReportMessages.REPORT_COMPLETED, reportId))
                .isEqualTo(ReportNotificationPublisher.eventIdFor(ReportMessages.REPORT_COMPLETED, reportId))
                .isNotEqualTo(ReportNotificationPublisher.eventIdFor(ReportMessages.REPORT_FAILED, reportId));
    }
}
