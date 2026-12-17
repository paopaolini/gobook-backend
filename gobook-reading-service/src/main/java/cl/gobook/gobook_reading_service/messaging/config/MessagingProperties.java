package cl.gobook.gobook_reading_service.messaging.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Configuración centralizada de nombres y parámetros de mensajería
 * (application-messaging.properties, prefijo gobook.messaging).
 * Ningún nombre de exchange, cola o routing key se escribe en el código.
 */
@Validated
@ConfigurationProperties(prefix = "gobook.messaging")
public record MessagingProperties(
        @NotNull Duration confirmTimeout,
        @Valid @NotNull Reports reports,
        @Valid @NotNull Notifications notifications) {

    public record Reports(
            @NotBlank String exchange,
            @NotBlank String queue,
            @NotBlank String routingKey,
            @NotBlank String retryExchange,
            @NotBlank String retryQueue,
            @NotBlank String retryRoutingKey,
            @Min(1000) @Max(600000) int retryTtlMs,
            @NotBlank String deadLetterExchange,
            @NotBlank String deadLetterQueue,
            @NotBlank String deadLetterRoutingKey,
            @Min(1) @Max(20) int deliveryLimit,
            @Min(0) @Max(10) int maxRetries) {
    }

    /** Reading solo publica en el exchange de notificaciones (lo declara Notification Service). */
    public record Notifications(
            @NotBlank String exchange,
            @NotBlank String reportCompletedRoutingKey,
            @NotBlank String reportFailedRoutingKey) {
    }
}
