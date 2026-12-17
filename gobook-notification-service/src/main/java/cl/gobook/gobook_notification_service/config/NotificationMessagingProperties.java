package cl.gobook.gobook_notification_service.config;

import java.time.Duration;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configuración centralizada de nombres del dominio notifications (prefijo gobook.messaging). */
@Validated
@ConfigurationProperties(prefix = "gobook.messaging")
public record NotificationMessagingProperties(
        @NotNull Duration confirmTimeout,
        @Valid @NotNull Notifications notifications) {

    public record Notifications(
            @NotBlank String exchange,
            @NotBlank String queue,
            @NotBlank String bindingPattern,
            @NotBlank String retryExchange,
            @NotBlank String retryQueue,
            @NotBlank String retryRoutingKey,
            @NotBlank String retryReturnRoutingKey,
            @Min(1000) @Max(600000) int retryTtlMs,
            @NotBlank String deadLetterExchange,
            @NotBlank String deadLetterQueue,
            @NotBlank String deadLetterRoutingKey,
            @Min(1) @Max(20) int deliveryLimit,
            @Min(0) @Max(10) int maxRetries) {
    }
}
