package cl.gobook.gobook_bff.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

/** Propagación del token y manejo de errores BFF -> Catalog, con un doble HTTP. */
class CatalogClientTests {

    private static final String BASE = "http://catalog.internal:8082";
    private static final String TOKEN = "header.payload.signature";

    private MockRestServiceServer server;
    private CatalogClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CatalogClient(builder.build(), URI.create(BASE));
    }

    @Test
    void forwardsOriginalAccessTokenOnlyToConfiguredService() {
        UUID id = UUID.randomUUID();
        server.expect(requestTo(BASE + "/api/v1/books/" + id))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andRespond(withSuccess("{\"id\":\"" + id + "\"}", MediaType.APPLICATION_JSON));

        ResponseEntity<byte[]> response = client.get("/api/v1/books/{id}", Map.of("id", id), null, TOKEN);

        server.verify();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(new String(response.getBody())).contains(id.toString());
    }

    @Test
    void queryValuesAreStrictlyEncodedAndCannotInjectParameters() {
        server.expect(requestTo(BASE + "/api/v1/books/search?title=a%26size%3D999%20b"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
        MultiValueMap<String, String> query = new LinkedMultiValueMap<>();
        query.add("title", "a&size=999 b");

        client.get("/api/v1/books/search", Map.of(), query, TOKEN);

        server.verify();
    }

    @Test
    void pathTemplatesOutsideTheApiAreRejected() {
        assertThatThrownBy(() -> client.get("http://evil.example/api/v1/books", Map.of(), null, TOKEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.get("/api/v1/../admin", Map.of(), null, TOKEN))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> client.get("//evil.example/api/v1/books", Map.of(), null, TOKEN))
                .isInstanceOf(IllegalArgumentException.class);
        server.verify();
    }

    @Test
    void postsJsonBodyAndPassesThroughCreatedStatus() {
        server.expect(requestTo(BASE + "/api/v1/books/resolve"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer " + TOKEN))
                .andExpect(content().json("{\"provider\":\"OPEN_LIBRARY\",\"externalId\":\"/works/OL1W\"}"))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body("{\"created\":true}"));

        ResponseEntity<byte[]> response = client.post("/api/v1/books/resolve",
                Map.of("provider", "OPEN_LIBRARY", "externalId", "/works/OL1W"), TOKEN);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void errorResponsesArePassedThrough() {
        server.expect(requestTo(BASE + "/api/v1/genres"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                        .body("{\"code\":\"EXTERNAL_PROVIDER_UNAVAILABLE\"}"));

        ResponseEntity<byte[]> response = client.get("/api/v1/genres", Map.of(), null, TOKEN);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(new String(response.getBody())).contains("EXTERNAL_PROVIDER_UNAVAILABLE");
    }

    @Test
    void redirectsAreNeverFollowedWithTheToken() {
        server.expect(requestTo(BASE + "/api/v1/genres"))
                .andRespond(withStatus(HttpStatus.FOUND).header(HttpHeaders.LOCATION, "https://evil.example/steal"));

        assertThatThrownBy(() -> client.get("/api/v1/genres", Map.of(), null, TOKEN))
                .isInstanceOfSatisfying(DependencyException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_GATEWAY));
        server.verify();
    }

    @Test
    void unreachableServiceBecomes503AndTimeoutBecomes504() {
        server.expect(requestTo(BASE + "/api/v1/genres")).andRespond(withException(new ConnectException("refused")));
        assertThatThrownBy(() -> client.get("/api/v1/genres", Map.of(), null, TOKEN))
                .isInstanceOfSatisfying(DependencyException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        server.reset();
        server.expect(requestTo(BASE + "/api/v1/genres")).andRespond(withException(new SocketTimeoutException("timed out")));
        assertThatThrownBy(() -> client.get("/api/v1/genres", Map.of(), null, TOKEN))
                .isInstanceOfSatisfying(DependencyException.class,
                        e -> assertThat(e.status()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));
    }

    @Test
    void baseUrlMustBeAnOrigin() {
        Duration timeout = Duration.ofSeconds(1);
        assertThat(new CatalogServiceProperties("http://localhost:8082", timeout, timeout).baseUri())
                .isEqualTo(URI.create("http://localhost:8082"));
        assertThatThrownBy(() -> new CatalogServiceProperties("ftp://localhost", timeout, timeout))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CatalogServiceProperties("http://user@localhost:8082", timeout, timeout))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
