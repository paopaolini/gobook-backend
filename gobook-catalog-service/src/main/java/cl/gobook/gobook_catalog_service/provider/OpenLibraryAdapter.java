package cl.gobook.gobook_catalog_service.provider;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Adaptador de Open Library (https://openlibrary.org/developers/api).
 *
 * Seguridad y resiliencia:
 * - URL base fija por configuración; los identificadores se validan con
 *   expresiones regulares antes de construir cualquier ruta.
 * - Nunca envía el JWT de goBook (cliente HTTP independiente, sin Authorization).
 * - User-Agent identificable; limitador global de 1 o 3 solicitudes/s.
 * - Timeouts por solicitud y un presupuesto total por operación: una
 *   solicitud solo comienza si queda tiempo suficiente para completarla.
 * - Caché acotada en memoria para búsquedas y obras.
 * - Los datos ausentes quedan en null: no se inventa información.
 */
public class OpenLibraryAdapter implements BookProvider {

    private static final Logger log = LoggerFactory.getLogger(OpenLibraryAdapter.class);

    public static final Pattern WORK_ID = Pattern.compile("^/works/OL\\d{1,12}W$");
    static final Pattern AUTHOR_ID = Pattern.compile("^/authors/OL\\d{1,12}A$");
    private static final Pattern YEAR = Pattern.compile("\\b(\\d{4})\\b");
    private static final String SEARCH_FIELDS = "key,title,author_name,first_publish_year,cover_i";
    private static final int MAX_TEXT = 500;

    private final RestClient restClient;
    private final OpenLibraryProperties properties;
    private final RequestRateLimiter rateLimiter;
    private final BoundedTtlCache<String, ExternalSearchPage> searchCache;
    private final BoundedTtlCache<String, ExternalWork> workCache;

    public OpenLibraryAdapter(RestClient restClient, OpenLibraryProperties properties, RequestRateLimiter rateLimiter) {
        this.restClient = restClient;
        this.properties = properties;
        this.rateLimiter = rateLimiter;
        this.searchCache = new BoundedTtlCache<>(properties.cacheMaxEntries(), properties.cacheTtl());
        this.workCache = new BoundedTtlCache<>(properties.cacheMaxEntries(), properties.cacheTtl());
    }

    /** Aplica la configuración común del cliente (sin request factory, para permitir dobles de prueba). */
    public static RestClient.Builder configure(RestClient.Builder builder, OpenLibraryProperties properties) {
        return builder
                .baseUrl(properties.baseUrl())
                .defaultHeader(HttpHeaders.USER_AGENT, properties.userAgent())
                .defaultHeader(HttpHeaders.ACCEPT, "application/json");
    }

    @Override
    public ExternalSearchPage search(String title, String author, int page, int size) {
        String key = normalize(title) + "|" + normalize(author) + "|" + page + "|" + size;
        var cached = searchCache.get(key);
        if (cached.isPresent()) {
            return cached.get();
        }

        Instant deadline = Instant.now().plus(properties.operationBudget());
        SearchResponse response = call(deadline, () -> restClient.get()
                .uri(builder -> {
                    builder.path("/search.json");
                    if (title != null && !title.isBlank()) {
                        builder.queryParam("title", title.strip());
                    }
                    if (author != null && !author.isBlank()) {
                        builder.queryParam("author", author.strip());
                    }
                    return builder
                            .queryParam("fields", SEARCH_FIELDS)
                            .queryParam("page", page + 1)
                            .queryParam("limit", size)
                            .build();
                })
                .retrieve()
                .body(SearchResponse.class));

        List<ExternalBook> items = new ArrayList<>();
        if (response != null && response.docs() != null) {
            for (SearchDoc doc : response.docs()) {
                if (doc.key() == null || !WORK_ID.matcher(doc.key()).matches() || isBlank(doc.title())) {
                    continue;
                }
                items.add(new ExternalBook(
                        doc.key(),
                        truncate(doc.title()),
                        doc.authorNames() == null ? List.of() : doc.authorNames().stream().limit(properties.maxAuthors()).toList(),
                        doc.firstPublishYear(),
                        doc.coverId() == null ? null : properties.coversBaseUrl() + "/b/id/" + doc.coverId() + "-M.jpg"));
            }
        }
        long total = response == null || response.numFound() == null ? items.size() : response.numFound();
        ExternalSearchPage result = new ExternalSearchPage(List.copyOf(items), total);
        searchCache.put(key, result);
        return result;
    }

    @Override
    public ExternalWork fetchWork(String workId, Instant deadline) {
        if (workId == null || !WORK_ID.matcher(workId).matches()) {
            throw new IllegalArgumentException("Invalid Open Library work identifier");
        }
        var cached = workCache.get(workId);
        if (cached.isPresent()) {
            return cached.get();
        }

        WorkResponse work;
        try {
            work = call(deadline, () -> restClient.get().uri(workId + ".json").retrieve().body(WorkResponse.class));
        } catch (ExternalProviderUnavailableException e) {
            if (e.getCause() instanceof RestClientResponseException rre
                    && rre.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
                throw new ExternalWorkNotFoundException(workId);
            }
            throw e;
        }
        if (work == null || isBlank(work.title())) {
            throw new ExternalWorkNotFoundException(workId);
        }

        List<String> authorNames = authorNames(work.authors(), deadline);
        Integer year = year(work.firstPublishDate());
        if (year == null) {
            year = firstPublishYearFromSearch(workId, deadline);
        }
        ExternalWork result = new ExternalWork(
                workId,
                truncate(work.title()),
                description(work.description()),
                year,
                authorNames);
        workCache.put(workId, result);
        return result;
    }

    /**
     * Consulta los nombres de autores hasta el máximo configurado. Si el
     * presupuesto no alcanza para otra consulta o un autor falla, se omite
     * (se importa con los autores obtenidos; nunca se inventan nombres).
     */
    private List<String> authorNames(List<WorkAuthor> authors, Instant deadline) {
        List<String> names = new ArrayList<>();
        if (authors == null) {
            return names;
        }
        for (WorkAuthor workAuthor : authors) {
            if (names.size() >= properties.maxAuthors()) {
                break;
            }
            String key = workAuthor.author() == null ? null : workAuthor.author().key();
            if (key == null || !AUTHOR_ID.matcher(key).matches()) {
                continue;
            }
            if (!hasTimeFor(deadline)) {
                log.warn("Open Library operation budget exhausted; remaining authors skipped");
                break;
            }
            try {
                AuthorResponse author = call(deadline,
                        () -> restClient.get().uri(key + ".json").retrieve().body(AuthorResponse.class));
                if (author != null && !isBlank(author.name())) {
                    names.add(truncate(author.name()));
                }
            } catch (ExternalProviderUnavailableException e) {
                log.warn("Open Library author lookup failed; author skipped");
            }
        }
        return names;
    }

    /**
     * Muchas obras no incluyen first_publish_date; el índice de búsqueda sí
     * expone first_publish_year. Consulta opcional: si no hay presupuesto o
     * falla, el año queda en null.
     */
    private Integer firstPublishYearFromSearch(String workId, Instant deadline) {
        if (!hasTimeFor(deadline)) {
            return null;
        }
        try {
            SearchResponse response = call(deadline, () -> restClient.get()
                    .uri(builder -> builder.path("/search.json")
                            .queryParam("q", "key:\"" + workId + "\"")
                            .queryParam("fields", "key,first_publish_year")
                            .queryParam("limit", 1)
                            .build())
                    .retrieve()
                    .body(SearchResponse.class));
            if (response != null && response.docs() != null) {
                return response.docs().stream()
                        .filter(doc -> workId.equals(doc.key()))
                        .map(SearchDoc::firstPublishYear)
                        .filter(java.util.Objects::nonNull)
                        .findFirst()
                        .orElse(null);
            }
        } catch (ExternalProviderUnavailableException e) {
            log.warn("Open Library publication year lookup failed; year left empty");
        }
        return null;
    }

    private boolean hasTimeFor(Instant deadline) {
        return !Instant.now().plus(properties.readTimeout()).isAfter(deadline);
    }

    /** Ejecuta una solicitud respetando el limitador y el presupuesto total. */
    private <T> T call(Instant deadline, java.util.function.Supplier<T> request) {
        Instant latestStart = deadline.minus(properties.readTimeout());
        if (Instant.now().isAfter(latestStart)) {
            throw new ExternalProviderUnavailableException("Open Library operation budget exhausted");
        }
        rateLimiter.acquire(latestStart);
        try {
            return request.get();
        } catch (RestClientResponseException e) {
            throw new ExternalProviderUnavailableException("Open Library responded " + e.getStatusCode().value(), e);
        } catch (RestClientException e) {
            throw new ExternalProviderUnavailableException("Open Library request failed", e);
        }
    }

    private static String description(Object value) {
        String text = null;
        if (value instanceof String s) {
            text = s;
        } else if (value instanceof Map<?, ?> map && map.get("value") instanceof String s) {
            text = s;
        }
        return isBlank(text) ? null : text.strip();
    }

    static Integer year(String date) {
        if (date == null) {
            return null;
        }
        Matcher matcher = YEAR.matcher(date);
        return matcher.find() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private static String truncate(String value) {
        String stripped = value.strip();
        return stripped.length() <= MAX_TEXT ? stripped : stripped.substring(0, MAX_TEXT);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String normalize(String value) {
        return value == null ? "" : value.strip().toLowerCase();
    }

    // --- Formatos de respuesta de Open Library (solo los campos utilizados) ---

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchResponse(Long numFound, List<SearchDoc> docs) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record SearchDoc(
            String key,
            String title,
            @JsonProperty("author_name") List<String> authorNames,
            @JsonProperty("first_publish_year") Integer firstPublishYear,
            @JsonProperty("cover_i") Long coverId) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WorkResponse(
            String title,
            Object description,
            @JsonProperty("first_publish_date") String firstPublishDate,
            List<WorkAuthor> authors) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record WorkAuthor(AuthorRef author) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AuthorRef(String key) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record AuthorResponse(String name) {
    }
}
