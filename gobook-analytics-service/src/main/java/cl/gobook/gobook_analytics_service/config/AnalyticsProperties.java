package cl.gobook.gobook_analytics_service.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Configuración centralizada de tópicos, grupos y manejo de errores (prefijo gobook.analytics). */
@Validated
@ConfigurationProperties(prefix = "gobook.analytics")
public record AnalyticsProperties(
        @Valid @NotNull Topics topics,
        @Valid @NotNull Groups groups,
        @NotBlank String deadLetterSuffix,
        @Min(1) @Max(12) int deadLetterPartitions,
        @Min(1) @Max(3) short deadLetterReplicas,
        @Min(1) @Max(12) int listenerConcurrency,
        @Min(100) long retryIntervalMs,
        @Min(0) @Max(10) long maxRetries) {

    public record Topics(@NotBlank String readingEvents, @NotBlank String reviewEvents) {
    }

    public record Groups(@NotBlank String reading, @NotBlank String reviews, @NotBlank String deadLetter) {
    }
}
