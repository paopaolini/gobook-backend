package cl.gobook.gobook_reading_service.messaging.reports;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.NotificationEvent;
import cl.gobook.gobook_reading_service.messaging.reports.ReportMessages.ReportRequestedMessage;
import cl.gobook.gobook_reading_service.messaging.support.TerminalMessageException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Serialización JSON explícita a tipos concretos (sin información de tipo en
 * cabeceras ni deserialización polimórfica). Un cuerpo inválido es un error
 * terminal: el mensaje va a la DLQ en lugar de descartarse o reintentarse.
 */
public class ReportMessageCodec {

    static final int MAX_BODY_BYTES = 16 * 1024;

    private final JsonMapper jsonMapper;

    public ReportMessageCodec(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public Message toMessage(ReportRequestedMessage payload) {
        return build(payload, payload.eventId().toString(), ReportMessages.REPORT_REQUESTED);
    }

    public Message toMessage(NotificationEvent payload) {
        return build(payload, payload.eventId().toString(), payload.type());
    }

    public ReportRequestedMessage readRequest(Message message) {
        MessageProperties props = message.getMessageProperties();
        if (!MessageProperties.CONTENT_TYPE_JSON.equals(props.getContentType())) {
            throw new TerminalMessageException("content-type no admitido");
        }
        byte[] body = message.getBody();
        if (body == null || body.length == 0 || body.length > MAX_BODY_BYTES) {
            throw new TerminalMessageException("cuerpo vacío o demasiado grande");
        }
        ReportRequestedMessage request;
        try {
            request = jsonMapper.readValue(body, ReportRequestedMessage.class);
        } catch (JacksonException e) {
            throw new TerminalMessageException("JSON inválido", e);
        }
        if (request == null || request.eventId() == null || request.reportId() == null) {
            throw new TerminalMessageException("faltan eventId o reportId");
        }
        return request;
    }

    private Message build(Object payload, String messageId, String type) {
        return MessageBuilder.withBody(jsonMapper.writeValueAsBytes(payload))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setContentEncoding("UTF-8")
                .setMessageId(messageId)
                .setType(type)
                .setDeliveryMode(MessageDeliveryMode.PERSISTENT)
                .build();
    }
}
