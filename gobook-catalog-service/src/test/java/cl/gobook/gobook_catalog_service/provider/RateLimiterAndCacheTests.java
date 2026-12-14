package cl.gobook.gobook_catalog_service.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class RateLimiterAndCacheTests {

    @Test
    void concurrentRequestsAreSpacedByTheGlobalLimit() throws Exception {
        RequestRateLimiter limiter = new RequestRateLimiter(10); // 100 ms entre solicitudes
        Instant far = Instant.now().plusSeconds(10);
        long start = System.nanoTime();

        List<Long> finished = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(4)) {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                tasks.add(() -> {
                    limiter.acquire(far);
                    return System.nanoTime() - start;
                });
            }
            for (Future<Long> future : executor.invokeAll(tasks)) {
                finished.add(future.get());
            }
        }

        // 4 solicitudes concurrentes a 10/s: la última no puede comenzar antes de ~300 ms.
        assertThat(finished.stream().mapToLong(Long::longValue).max().orElseThrow())
                .isGreaterThanOrEqualTo(Duration.ofMillis(280).toNanos());
    }

    @Test
    void waitBeyondDeadlineIsRejected() {
        RequestRateLimiter limiter = new RequestRateLimiter(1);
        limiter.acquire(Instant.now().plusSeconds(5));

        assertThatThrownBy(() -> limiter.acquire(Instant.now().plusMillis(100)))
                .isInstanceOf(ExternalProviderUnavailableException.class);
    }

    @Test
    void cacheExpiresAndIsBounded() {
        AtomicLong clock = new AtomicLong();
        BoundedTtlCache<String, String> cache = new BoundedTtlCache<>(2, Duration.ofNanos(100), clock::get);

        cache.put("a", "1");
        cache.put("b", "2");
        cache.put("c", "3");
        assertThat(cache.size()).isEqualTo(2);
        assertThat(cache.get("a")).isEmpty();
        assertThat(cache.get("c")).contains("3");

        clock.set(100);
        assertThat(cache.get("c")).isEmpty();
    }
}
