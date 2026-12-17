package cl.gobook.gobook_rabbitmq_admin_service.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * DTO validados de la API de administración. La validación declarativa
 * rechaza formatos inválidos (400); la política de recursos protegidos se
 * aplica después en RabbitAdminService (403).
 */
public final class AdminDtos {

    public static final String NAME_PATTERN = "^gobook\\.[a-z0-9]+(\\.[a-z0-9-]+)*$";
    public static final String NAME_MESSAGE = "must match gobook.<segment>[.<segment>] (lowercase, digits, '-')";

    private AdminDtos() {
    }

    public record CreateQueueRequest(
            @NotBlank @Size(max = 120) @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name,
            @Pattern(regexp = "classic|quorum", message = "must be classic or quorum") String type,
            Boolean durable,
            @Min(1000) @Max(86_400_000) Integer messageTtlMs,
            @Size(max = 120) @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String deadLetterExchange) {

        public String typeOrDefault() {
            return type == null ? "quorum" : type;
        }

        public boolean durableOrDefault() {
            return durable == null || durable;
        }
    }

    public record CreateExchangeRequest(
            @NotBlank @Size(max = 120) @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String name,
            @NotBlank @Pattern(regexp = "direct|topic|fanout|headers",
                    message = "must be direct, topic, fanout or headers") String type,
            Boolean durable) {

        public boolean durableOrDefault() {
            return durable == null || durable;
        }
    }

    /**
     * Binding cola-exchange. Para exchanges headers se envían headers (valores
     * texto, máx. 10) y match (all|any); el routingKey se ignora en ese caso.
     */
    public record BindingRequest(
            @NotBlank @Size(max = 120) @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String exchange,
            @NotBlank @Size(max = 120) @Pattern(regexp = NAME_PATTERN, message = NAME_MESSAGE) String queue,
            @Size(max = 255) @Pattern(regexp = "^[A-Za-z0-9._*#-]*$",
                    message = "may contain letters, digits, '.', '_', '-', '*', '#'") String routingKey,
            @Size(max = 10) Map<@NotBlank @Size(max = 64) @Pattern(regexp = "^[A-Za-z0-9_-]+$") String,
                    @NotBlank @Size(max = 255) String> headers,
            @Pattern(regexp = "all|any", message = "must be all or any") String match) {

        public String routingKeyOrEmpty() {
            return routingKey == null ? "" : routingKey;
        }

        public boolean isHeadersBinding() {
            return headers != null && !headers.isEmpty();
        }
    }

    public record QueueInfoResponse(String name, long messageCount, int consumerCount) {
    }

    public record ResourceResponse(String kind, String name, String status) {
    }
}
