package cl.gobook.gobook_catalog_service.provider;

import java.time.Duration;
import java.time.Instant;

/**
 * Limitador global de solicitudes salientes (una instancia por proceso).
 *
 * Reserva turnos espaciados de forma atómica, por lo que las solicitudes
 * concurrentes nunca superan la tasa configurada. La espera ocurre fuera
 * del bloqueo. Si el turno disponible queda después del plazo indicado,
 * se rechaza sin consumir el turno.
 */
public class RequestRateLimiter {

    private final long intervalNanos;
    private long nextSlotNanos;

    public RequestRateLimiter(int permitsPerSecond) {
        if (permitsPerSecond < 1) {
            throw new IllegalArgumentException("permitsPerSecond must be positive");
        }
        this.intervalNanos = Duration.ofSeconds(1).toNanos() / permitsPerSecond;
        this.nextSlotNanos = System.nanoTime();
    }

    /**
     * Espera un turno disponible.
     *
     * @param latestStart instante máximo en que la solicitud puede comenzar
     * @throws ExternalProviderUnavailableException si no hay turno antes de latestStart
     */
    public void acquire(Instant latestStart) {
        long waitNanos = reserve(Duration.between(Instant.now(), latestStart).toNanos());
        if (waitNanos > 0) {
            try {
                Thread.sleep(Duration.ofNanos(waitNanos));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new ExternalProviderUnavailableException("Interrupted while waiting for rate limit", e);
            }
        }
    }

    private synchronized long reserve(long maxWaitNanos) {
        long now = System.nanoTime();
        long slot = Math.max(now, nextSlotNanos);
        long wait = slot - now;
        if (wait > maxWaitNanos) {
            throw new ExternalProviderUnavailableException("Rate limit wait exceeds the operation budget");
        }
        nextSlotNanos = slot + intervalNanos;
        return wait;
    }
}
