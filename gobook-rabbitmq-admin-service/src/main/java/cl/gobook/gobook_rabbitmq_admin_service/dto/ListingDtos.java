package cl.gobook.gobook_rabbitmq_admin_service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Listados del vhost gobook. Los registros *Source reflejan solo las columnas
 * pedidas a la API de gestión; las respuestas públicas exponen un subconjunto
 * mínimo y marcan los recursos protegidos (dominios esenciales y amq.*).
 */
public final class ListingDtos {

    private ListingDtos() {
    }

    // ---- Respuestas de la API

    public record QueueSummary(String name, String type, boolean durable, long messages, long consumers,
            boolean protectedResource) {
    }

    public record ExchangeSummary(String name, String type, boolean durable, boolean protectedResource) {
    }

    public record BindingSummary(String source, String destination, String destinationType, String routingKey,
            boolean protectedResource) {
    }

    // ---- Formato de la API HTTP de gestión de RabbitMQ (campos desconocidos ignorados)

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record QueueSource(String name, String type, Boolean durable, Long messages, Long consumers) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ExchangeSource(String name, String type, Boolean durable) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record BindingSource(String source, String destination,
            @JsonProperty("destination_type") String destinationType,
            @JsonProperty("routing_key") String routingKey) {
    }
}
