package cl.gobook.gobook_analytics_service.service;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import cl.gobook.gobook_analytics_service.dto.ReadingEvent;
import cl.gobook.gobook_analytics_service.dto.ReviewEvent;

/**
 * Estadísticas de lectura y reseñas (lógica de negocio sin dependencias de Kafka).
 * Agregados en memoria, reconstruibles releyendo los tópicos gracias a la retención
 * (BD propia aplazada). Idempotencia por eventId en memoria acotada.
 */
@Service
public class AnalyticsService {

    public enum Result {
        APPLIED,
        DUPLICATE
    }

    static final int MAX_REMEMBERED = 50_000;

    private static final Logger log = LoggerFactory.getLogger(AnalyticsService.class);

    private final Validator validator;
    private final Map<String, AtomicLong> eventsByType = new ConcurrentHashMap<>();
    private final Map<String, AtomicLong> libraryByStatus = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> ratingByReview = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> bookByReview = new ConcurrentHashMap<>();
    private final Set<UUID> processed = Collections.synchronizedSet(Collections.newSetFromMap(
            new LinkedHashMap<UUID, Boolean>() {
                @Override
                protected boolean removeEldestEntry(Map.Entry<UUID, Boolean> eldest) {
                    return size() > MAX_REMEMBERED;
                }
            }));

    public AnalyticsService(Validator validator) {
        this.validator = validator;
    }

    public Result recordReading(ReadingEvent event) {
        validate(event);
        if (!processed.add(event.eventId())) {
            return Result.DUPLICATE;
        }
        count(eventsByType, event.type());
        count(libraryByStatus, event.status());
        return Result.APPLIED;
    }

    public Result recordReview(ReviewEvent event) {
        validate(event);
        if (!processed.add(event.eventId())) {
            return Result.DUPLICATE;
        }
        count(eventsByType, event.type());
        if ("REVIEW_DELETED".equals(event.type())) {
            ratingByReview.remove(event.reviewId());
            bookByReview.remove(event.reviewId());
        } else {
            ratingByReview.put(event.reviewId(), event.rating());
            bookByReview.put(event.reviewId(), event.bookId());
        }
        return Result.APPLIED;
    }

    public long eventsOfType(String type) {
        AtomicLong value = eventsByType.get(type);
        return value == null ? 0 : value.get();
    }

    public long libraryStatusChanges(String status) {
        AtomicLong value = libraryByStatus.get(status);
        return value == null ? 0 : value.get();
    }

    /** Valoración media actual de un libro (null si no tiene reseñas). */
    public Double averageRating(UUID bookId) {
        return bookByReview.entrySet().stream()
                .filter(e -> e.getValue().equals(bookId))
                .mapToInt(e -> ratingByReview.getOrDefault(e.getKey(), 0))
                .average()
                .stream().boxed().findFirst().orElse(null);
    }

    public Map<String, Long> summary() {
        return eventsByType.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> e.getValue().get()));
    }

    private <T> void validate(T event) {
        if (event == null) {
            throw new InvalidEventException("evento vacío");
        }
        Set<ConstraintViolation<T>> violations = validator.validate(event);
        if (!violations.isEmpty()) {
            throw new InvalidEventException("evento inválido: " + violations.stream()
                    .map(v -> v.getPropertyPath().toString()).sorted().collect(Collectors.joining(",")));
        }
    }

    private static void count(Map<String, AtomicLong> map, String key) {
        map.computeIfAbsent(key, k -> new AtomicLong()).incrementAndGet();
    }

    void logSummary() {
        log.info("Resumen analytics: {}", summary());
    }
}
