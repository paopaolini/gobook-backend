package cl.gobook.gobook_rabbitmq_admin_service.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Exchange;
import org.springframework.amqp.core.ExchangeBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitOperations;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.ShutdownSignalException;

import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.BindingRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateExchangeRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.CreateQueueRequest;
import cl.gobook.gobook_rabbitmq_admin_service.dto.AdminDtos.QueueInfoResponse;

/**
 * Lógica de administración de RabbitMQ (separada del controlador REST).
 *
 * - Cada nombre pasa por ResourceNamePolicy (solo gobook.*, sin dominios protegidos).
 * - Crear un recurso existente responde 409 (no se redeclara con otros argumentos).
 * - Eliminar colas usa if-unused/if-empty (por defecto true) y exchanges if-unused.
 * - Los bindings verifican que la cola y el exchange existan y sean administrables.
 * - Los errores del broker se traducen: 403 ACCESS_REFUSED, 404 NOT_FOUND,
 *   406 PRECONDITION_FAILED -> 409. Auditoría con el sub del administrador.
 */
@Service
public class RabbitAdminService {

    private static final Logger audit = LoggerFactory.getLogger("gobook.audit.rabbitmq");

    private final AmqpAdmin admin;
    private final RabbitOperations rabbit;
    private final ResourceNamePolicy policy;

    public RabbitAdminService(AmqpAdmin admin, RabbitOperations rabbit, ResourceNamePolicy policy) {
        this.admin = admin;
        this.rabbit = rabbit;
        this.policy = policy;
    }

    // ---------- Colas ----------

    public QueueInfoResponse createQueue(String actor, CreateQueueRequest request) {
        policy.requireManageable(request.name());
        if (request.deadLetterExchange() != null) {
            policy.requireManageable(request.deadLetterExchange());
        }
        boolean quorum = "quorum".equals(request.typeOrDefault());
        if (quorum && !request.durableOrDefault()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_QUEUE", "Quorum queues must be durable.");
        }
        if (queueExists(request.name())) {
            throw conflict("QUEUE_ALREADY_EXISTS", "The queue already exists.");
        }
        QueueBuilder builder = request.durableOrDefault()
                ? QueueBuilder.durable(request.name()) : QueueBuilder.nonDurable(request.name());
        if (quorum) {
            builder.quorum();
        }
        if (request.messageTtlMs() != null) {
            builder.ttl(request.messageTtlMs());
        }
        if (request.deadLetterExchange() != null) {
            builder.deadLetterExchange(request.deadLetterExchange());
        }
        Queue queue = builder.build();
        broker(() -> admin.declareQueue(queue));
        auditLog(actor, "CREATE_QUEUE", request.name());
        return new QueueInfoResponse(request.name(), 0, 0);
    }

    public QueueInfoResponse getQueue(String name) {
        policy.requireManageable(name);
        Properties info = broker(() -> admin.getQueueProperties(name));
        if (info == null) {
            throw notFound("QUEUE_NOT_FOUND", "Queue not found.");
        }
        return new QueueInfoResponse(name,
                ((Number) info.getOrDefault(RabbitAdmin.QUEUE_MESSAGE_COUNT, 0)).longValue(),
                ((Number) info.getOrDefault(RabbitAdmin.QUEUE_CONSUMER_COUNT, 0)).intValue());
    }

    /**
     * Las quorum queues no admiten if-unused/if-empty en el broker (540): las
     * condiciones se comprueban antes en la aplicación. Para colas classic se
     * envían además al broker, que las aplica de forma atómica.
     */
    public void deleteQueue(String actor, String name, boolean ifUnused, boolean ifEmpty) {
        QueueInfoResponse info = getQueue(name);
        if (ifUnused && info.consumerCount() > 0) {
            throw conflict("QUEUE_IN_USE", "The queue has consumers.");
        }
        if (ifEmpty && info.messageCount() > 0) {
            throw conflict("QUEUE_NOT_EMPTY", "The queue has messages.");
        }
        try {
            admin.deleteQueue(name, ifUnused, ifEmpty);
        } catch (AmqpException e) {
            if (replyCode(e) != AMQP.NOT_IMPLEMENTED) {
                throw translate(e);
            }
            broker(() -> admin.deleteQueue(name));
        }
        auditLog(actor, "DELETE_QUEUE", name);
    }

    // ---------- Exchanges ----------

    public void createExchange(String actor, CreateExchangeRequest request) {
        policy.requireManageable(request.name());
        if (exchangeExists(request.name())) {
            throw conflict("EXCHANGE_ALREADY_EXISTS", "The exchange already exists.");
        }
        Exchange exchange = new ExchangeBuilder(request.name(), request.type())
                .durable(request.durableOrDefault()).build();
        broker(() -> {
            admin.declareExchange(exchange);
            return null;
        });
        auditLog(actor, "CREATE_EXCHANGE", request.name());
    }

    /** Solo elimina exchanges sin bindings (if-unused); en uso -> 409. */
    public void deleteExchange(String actor, String name) {
        policy.requireManageable(name);
        if (!exchangeExists(name)) {
            throw notFound("EXCHANGE_NOT_FOUND", "Exchange not found.");
        }
        broker(() -> rabbit.execute(channel -> channel.exchangeDelete(name, true)));
        auditLog(actor, "DELETE_EXCHANGE", name);
    }

    // ---------- Bindings ----------

    public void createBinding(String actor, BindingRequest request) {
        Binding binding = validatedBinding(request);
        broker(() -> {
            admin.declareBinding(binding);
            return null;
        });
        auditLog(actor, "CREATE_BINDING", describe(request));
    }

    public void deleteBinding(String actor, BindingRequest request) {
        Binding binding = validatedBinding(request);
        broker(() -> {
            admin.removeBinding(binding);
            return null;
        });
        auditLog(actor, "DELETE_BINDING", describe(request));
    }

    private Binding validatedBinding(BindingRequest request) {
        policy.requireManageable(request.exchange());
        policy.requireManageable(request.queue());
        if (!exchangeExists(request.exchange())) {
            throw notFound("EXCHANGE_NOT_FOUND", "Exchange not found.");
        }
        if (!queueExists(request.queue())) {
            throw notFound("QUEUE_NOT_FOUND", "Queue not found.");
        }
        Map<String, Object> arguments = new HashMap<>();
        if (request.isHeadersBinding()) {
            arguments.putAll(request.headers());
            arguments.put("x-match", request.match() == null ? "all" : request.match());
        } else if (request.match() != null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_BINDING", "match requires headers.");
        }
        return new Binding(request.queue(), Binding.DestinationType.QUEUE, request.exchange(),
                request.isHeadersBinding() ? "" : request.routingKeyOrEmpty(), arguments);
    }

    // ---------- Auxiliares ----------

    private boolean queueExists(String name) {
        return broker(() -> admin.getQueueProperties(name)) != null;
    }

    /** Declaración pasiva: 404 del broker significa que no existe. */
    private boolean exchangeExists(String name) {
        try {
            rabbit.execute(channel -> channel.exchangeDeclarePassive(name));
            return true;
        } catch (AmqpException e) {
            if (replyCode(e) == AMQP.NOT_FOUND) {
                return false;
            }
            throw translate(e);
        }
    }

    private static <T> T broker(Supplier<T> call) {
        try {
            return call.get();
        } catch (AmqpException e) {
            throw translate(e);
        }
    }

    static ApiException translate(AmqpException e) {
        return switch (replyCode(e)) {
            case AMQP.ACCESS_REFUSED -> new ApiException(HttpStatus.FORBIDDEN, "BROKER_ACCESS_REFUSED",
                    "The broker denied the operation for this resource.");
            case AMQP.NOT_FOUND -> notFound("RESOURCE_NOT_FOUND", "Resource not found.");
            case AMQP.PRECONDITION_FAILED -> conflict("PRECONDITION_FAILED",
                    "The resource is in use, not empty or declared with different arguments.");
            default -> new ApiException(HttpStatus.BAD_GATEWAY, "BROKER_ERROR", "The broker operation failed.");
        };
    }

    private static final java.util.regex.Pattern REPLY_CODE = java.util.regex.Pattern.compile("reply-code=(\\d{3})");

    /** Código AMQP del cierre de canal: del método Channel.Close o, en su defecto, del mensaje. */
    static int replyCode(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof ShutdownSignalException sse && sse.getReason() instanceof AMQP.Channel.Close close) {
                return close.getReplyCode();
            }
            java.util.regex.Matcher m = t.getMessage() == null ? null : REPLY_CODE.matcher(t.getMessage());
            if (m != null && m.find()) {
                return Integer.parseInt(m.group(1));
            }
        }
        return -1;
    }

    private static ApiException notFound(String code, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, code, message);
    }

    private static ApiException conflict(String code, String message) {
        return new ApiException(HttpStatus.CONFLICT, code, message);
    }

    private static String describe(BindingRequest r) {
        return r.exchange() + "->" + r.queue() + (r.isHeadersBinding() ? " [headers]" : " [" + r.routingKeyOrEmpty() + "]");
    }

    /** Auditoría: sub del administrador, operación y recurso; nunca tokens ni credenciales. */
    private static void auditLog(String actor, String operation, String resource) {
        audit.info("AUDIT actor={} operation={} resource={} result=OK", actor, operation, resource);
    }
}
