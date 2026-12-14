package cl.gobook.gobook_catalog_service.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.SocketTimeoutException;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.ExpectedCount;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalSearchPage;
import cl.gobook.gobook_catalog_service.provider.BookProvider.ExternalWork;

/** Pruebas del adaptador con un doble HTTP: no dependen de Open Library real. */
class OpenLibraryAdapterTests {

    private static final String BASE = "https://openlibrary.org";

    private MockRestServiceServer server;
    private OpenLibraryAdapter adapter;

    static OpenLibraryProperties properties(String contact) {
        return new OpenLibraryProperties(BASE, "https://covers.openlibrary.org", contact,
                Duration.ofSeconds(3), Duration.ofSeconds(4), Duration.ofSeconds(8), 5, 200, Duration.ofMinutes(10));
    }

    @BeforeEach
    void setUp() {
        OpenLibraryProperties properties = properties("");
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        adapter = new OpenLibraryAdapter(
                OpenLibraryAdapter.configure(builder, properties).build(), properties, new RequestRateLimiter(1000));
    }

    private static Instant deadline() {
        return Instant.now().plusSeconds(8);
    }

    @Test
    void searchMapsResultsSendsUserAgentAndNeverAuthorization() {
        server.expect(requestTo(allOf(startsWith(BASE + "/search.json?"),
                        containsString("title=Dune"), containsString("page=1"), containsString("limit=10"))))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.USER_AGENT, startsWith("goBook/0.1")))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("""
                        {"numFound": 42, "docs": [
                          {"key": "/works/OL45883W", "title": "Dune", "author_name": ["Frank Herbert"],
                           "first_publish_year": 1965, "cover_i": 123},
                          {"key": "/works/OL1W", "title": "No data"},
                          {"key": "https://evil.example/works/OL2W", "title": "Invalid key"}
                        ]}""", MediaType.APPLICATION_JSON));

        ExternalSearchPage page = adapter.search("Dune", null, 0, 10);

        server.verify();
        assertThat(page.totalElements()).isEqualTo(42);
        assertThat(page.items()).hasSize(2);
        assertThat(page.items().get(0).externalId()).isEqualTo("/works/OL45883W");
        assertThat(page.items().get(0).authorNames()).containsExactly("Frank Herbert");
        assertThat(page.items().get(0).coverUrl()).isEqualTo("https://covers.openlibrary.org/b/id/123-M.jpg");
        // Datos ausentes: no se inventan.
        assertThat(page.items().get(1).firstPublishYear()).isNull();
        assertThat(page.items().get(1).authorNames()).isEmpty();
        assertThat(page.items().get(1).coverUrl()).isNull();
    }

    @Test
    void searchResultsAreCached() {
        server.expect(ExpectedCount.once(), requestTo(startsWith(BASE + "/search.json")))
                .andRespond(withSuccess("{\"numFound\": 0, \"docs\": []}", MediaType.APPLICATION_JSON));

        adapter.search("Dune", null, 0, 10);
        adapter.search("  dune ", null, 0, 10);

        server.verify();
    }

    @Test
    void serverErrorBecomesProviderUnavailable() {
        server.expect(requestTo(startsWith(BASE + "/search.json"))).andRespond(withServerError());

        assertThatThrownBy(() -> adapter.search("Dune", null, 0, 10))
                .isInstanceOf(ExternalProviderUnavailableException.class);
    }

    @Test
    void rateLimitResponseBecomesProviderUnavailable() {
        server.expect(requestTo(startsWith(BASE + "/search.json"))).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));

        assertThatThrownBy(() -> adapter.search("Dune", null, 0, 10))
                .isInstanceOf(ExternalProviderUnavailableException.class);
    }

    @Test
    void timeoutBecomesProviderUnavailable() {
        server.expect(requestTo(BASE + "/works/OL45883W.json"))
                .andRespond(withException(new SocketTimeoutException("read timed out")));

        assertThatThrownBy(() -> adapter.fetchWork("/works/OL45883W", deadline()))
                .isInstanceOf(ExternalProviderUnavailableException.class);
    }

    @Test
    void fetchWorkMapsDataAndAuthors() {
        server.expect(requestTo(BASE + "/works/OL45883W.json"))
                .andExpect(headerDoesNotExist(HttpHeaders.AUTHORIZATION))
                .andRespond(withSuccess("""
                        {"title": "Dune", "description": {"type": "/type/text", "value": "Desert planet."},
                         "first_publish_date": "August 1965",
                         "authors": [{"author": {"key": "/authors/OL79034A"}}, {"author": {"key": "bad"}}]}""",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/authors/OL79034A.json"))
                .andRespond(withSuccess("{\"name\": \"Frank Herbert\"}", MediaType.APPLICATION_JSON));

        ExternalWork work = adapter.fetchWork("/works/OL45883W", deadline());

        server.verify();
        assertThat(work.title()).isEqualTo("Dune");
        assertThat(work.synopsis()).isEqualTo("Desert planet.");
        assertThat(work.firstPublishYear()).isEqualTo(1965);
        assertThat(work.authorNames()).containsExactly("Frank Herbert");
    }

    @Test
    void fetchWorkKeepsMissingDataAsNullAndSkipsFailedAuthors() {
        server.expect(requestTo(BASE + "/works/OL1W.json"))
                .andRespond(withSuccess("{\"title\": \"Untitled data\", \"authors\": [{\"author\": {\"key\": \"/authors/OL1A\"}}]}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE + "/authors/OL1A.json")).andRespond(withServerError());
        server.expect(requestTo(startsWith(BASE + "/search.json?q=key")))
                .andRespond(withSuccess("{\"numFound\": 0, \"docs\": []}", MediaType.APPLICATION_JSON));

        ExternalWork work = adapter.fetchWork("/works/OL1W", deadline());

        server.verify();
        assertThat(work.synopsis()).isNull();
        assertThat(work.firstPublishYear()).isNull();
        assertThat(work.authorNames()).isEmpty();
    }

    @Test
    void missingWorkDateFallsBackToSearchIndexYear() {
        server.expect(requestTo(BASE + "/works/OL893414W.json"))
                .andRespond(withSuccess("{\"title\": \"Dune\", \"description\": \"Arrakis\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(allOf(startsWith(BASE + "/search.json?q=key"), containsString("OL893414W"))))
                .andRespond(withSuccess("{\"docs\": [{\"key\": \"/works/OL893414W\", \"first_publish_year\": 1965}]}",
                        MediaType.APPLICATION_JSON));

        ExternalWork work = adapter.fetchWork("/works/OL893414W", deadline());

        server.verify();
        assertThat(work.firstPublishYear()).isEqualTo(1965);
        assertThat(work.synopsis()).isEqualTo("Arrakis");
    }

    @Test
    void missingWorkBecomesNotFound() {
        server.expect(requestTo(BASE + "/works/OL999W.json")).andRespond(withResourceNotFound());

        assertThatThrownBy(() -> adapter.fetchWork("/works/OL999W", deadline()))
                .isInstanceOf(ExternalWorkNotFoundException.class);
    }

    @Test
    void invalidIdentifierIsRejectedWithoutRequest() {
        assertThatThrownBy(() -> adapter.fetchWork("https://evil.example/works/OL1W", deadline()))
                .isInstanceOf(IllegalArgumentException.class);
        server.verify();
    }

    @Test
    void exhaustedBudgetFailsWithoutRequest() {
        assertThatThrownBy(() -> adapter.fetchWork("/works/OL45883W", Instant.now()))
                .isInstanceOf(ExternalProviderUnavailableException.class);
        server.verify();
    }

    @Test
    void rateDependsOnValidContact() {
        assertThat(properties("").permitsPerSecond()).isEqualTo(1);
        assertThat(properties("not a contact").permitsPerSecond()).isEqualTo(1);
        assertThat(properties("team@example.org").permitsPerSecond()).isEqualTo(3);
        assertThat(properties("team@example.org").userAgent()).contains("team@example.org");
        assertThat(properties("").userAgent()).isEqualTo("goBook/0.1 (academic project)");
    }

    @Test
    void yearIsExtractedOnlyWhenPresent() {
        assertThat(OpenLibraryAdapter.year("1965")).isEqualTo(1965);
        assertThat(OpenLibraryAdapter.year("unknown")).isNull();
        assertThat(OpenLibraryAdapter.year(null)).isNull();
    }
}
