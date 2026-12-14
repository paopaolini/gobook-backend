package cl.gobook.gobook_bff.catalog;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.util.MultiValueMap;

import cl.gobook.gobook_bff.client.CatalogClient;
import cl.gobook.gobook_bff.client.DependencyException;
import cl.gobook.gobook_bff.security.TestJwtDecoderConfig;
import cl.gobook.gobook_bff.security.TestJwtFactory;

/** Exposición de API-005 a API-009 en el BFF: autorización y propagación del token. */
@SpringBootTest(properties = {
        "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
        "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
        "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE,
        "gobook.security.cors.allowed-origins=http://localhost:4200"
})
@AutoConfigureMockMvc
@Import(TestJwtDecoderConfig.class)
class CatalogProxyTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogClient catalogClient;

    private static ResponseEntity<byte[]> json(String body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body.getBytes());
    }

    @Test
    void requestsWithoutTokenAreRejectedBeforeReachingCatalog() throws Exception {
        mockMvc.perform(get("/api/v1/books")).andExpect(status().isUnauthorized());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void tokenWithoutCatalogRoleIsForbidden() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims.claim("cognito:groups", List.of()));

        mockMvc.perform(get("/api/v1/genres").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isForbidden());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void readerRequestForwardsTheSameAccessTokenToCatalog() throws Exception {
        String token = TestJwtFactory.validReaderToken();
        when(catalogClient.get(eq("/api/v1/genres"), anyMap(), any(), any())).thenReturn(json("[]"));

        mockMvc.perform(get("/api/v1/genres").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        verify(catalogClient).get(eq("/api/v1/genres"), anyMap(), any(), eq(token));
    }

    @Test
    @SuppressWarnings("unchecked")
    void onlyWhitelistedQueryParametersAreForwarded() throws Exception {
        String token = TestJwtFactory.validAdminToken();
        UUID genreId = UUID.randomUUID();
        when(catalogClient.get(eq("/api/v1/books"), anyMap(), any(), any())).thenReturn(json("{}"));

        mockMvc.perform(get("/api/v1/books")
                        .param("genreId", genreId.toString())
                        .param("page", "1")
                        .param("target", "http://evil.example")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk());

        ArgumentCaptor<MultiValueMap<String, String>> query = ArgumentCaptor.forClass(MultiValueMap.class);
        verify(catalogClient).get(eq("/api/v1/books"), anyMap(), query.capture(), eq(token));
        org.assertj.core.api.Assertions.assertThat(query.getValue().keySet()).containsExactlyInAnyOrder("genreId", "page");
    }

    @Test
    void bookIdMustBeUuid() throws Exception {
        mockMvc.perform(get("/api/v1/books/not-a-uuid")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwtFactory.validReaderToken()))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void resolveValidatesBodyAndPassesThroughCreated() throws Exception {
        String token = TestJwtFactory.validReaderToken();
        when(catalogClient.post(eq("/api/v1/books/resolve"), any(), eq(token)))
                .thenReturn(ResponseEntity.status(201).contentType(MediaType.APPLICATION_JSON).body("{\"created\":true}".getBytes()));

        mockMvc.perform(post("/api/v1/books/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"OPEN_LIBRARY\",\"externalId\":\"/works/OL1W\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.created").value(true));

        mockMvc.perform(post("/api/v1/books/resolve").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void catalogDownBecomes503WithCode() throws Exception {
        when(catalogClient.get(eq("/api/v1/books/{id}"), anyMap(), any(), any()))
                .thenThrow(DependencyException.unavailable(new RuntimeException("refused")));

        mockMvc.perform(get("/api/v1/books/" + UUID.randomUUID())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwtFactory.validReaderToken()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_UNAVAILABLE"));
    }

    @Test
    void detailUsesUuidPathVariable() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalogClient.get(eq("/api/v1/books/{id}"), eq(Map.of("id", id)), any(), any())).thenReturn(json("{}"));

        mockMvc.perform(get("/api/v1/books/" + id)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestJwtFactory.validReaderToken()))
                .andExpect(status().isOk());
    }
}
