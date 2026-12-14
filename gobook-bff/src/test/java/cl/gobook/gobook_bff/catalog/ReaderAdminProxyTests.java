package cl.gobook.gobook_bff.catalog;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import cl.gobook.gobook_bff.client.CatalogClient;
import cl.gobook.gobook_bff.client.DependencyException;
import cl.gobook.gobook_bff.client.ReadingClient;
import cl.gobook.gobook_bff.client.UserClient;
import cl.gobook.gobook_bff.security.TestJwtDecoderConfig;
import cl.gobook.gobook_bff.security.TestJwtFactory;

/** Sprints 6-7 en el BFF: autorización, propagación del token y composición de respuestas. */
@SpringBootTest(properties = {
        "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
        "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
        "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE,
        "gobook.security.cors.allowed-origins=http://localhost:4200"
})
@AutoConfigureMockMvc
@Import(TestJwtDecoderConfig.class)
class ReaderAdminProxyTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogClient catalogClient;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private ReadingClient readingClient;

    private static ResponseEntity<byte[]> json(String body) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(body.getBytes());
    }

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    @Test
    void internalEndpointsAreNeverExposed() throws Exception {
        mockMvc.perform(get("/api/v1/internal/identity")
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validAdminToken())))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userClient, readingClient, catalogClient);
    }

    @Test
    void readerCannotUseAdminEndpoints() throws Exception {
        mockMvc.perform(post("/api/v1/admin/genres")
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(catalogClient);
    }

    @Test
    void adminCanCreateGenreForwardingToken() throws Exception {
        String token = TestJwtFactory.validAdminToken();
        when(catalogClient.send(eq(HttpMethod.POST), eq("/api/v1/admin/genres"), anyMap(), any(), eq(token)))
                .thenReturn(ResponseEntity.status(201).contentType(MediaType.APPLICATION_JSON).body("{}".getBytes()));

        mockMvc.perform(post("/api/v1/admin/genres").header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Clásicos\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void profileRequiresReaderOrAdminRole() throws Exception {
        String noRole = TestJwtFactory.accessToken(claims -> claims.claim("cognito:groups", List.of()));
        mockMvc.perform(get("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, bearer(noRole)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(userClient);
    }

    @Test
    void profileForwardsSameTokenToUserService() throws Exception {
        String token = TestJwtFactory.validReaderToken();
        when(userClient.get(eq("/api/v1/me/profile"), anyMap(), any(), eq(token))).thenReturn(json("{\"username\":\"ana\"}"));

        mockMvc.perform(get("/api/v1/me/profile").header(HttpHeaders.AUTHORIZATION, bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("ana"));
        verify(userClient).get(eq("/api/v1/me/profile"), anyMap(), any(), eq(token));
    }

    @Test
    void libraryStatusUpdateGoesToReadingService() throws Exception {
        String token = TestJwtFactory.validReaderToken();
        UUID id = UUID.randomUUID();
        when(readingClient.send(eq(HttpMethod.PATCH), eq("/api/v1/me/library/{id}"), anyMap(), any(), eq(token)))
                .thenReturn(json("{\"status\":\"COMPLETED\"}"));

        mockMvc.perform(patch("/api/v1/me/library/" + id).header(HttpHeaders.AUTHORIZATION, bearer(token))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"COMPLETED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void bookDetailIncludesRealRating() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalogClient.get(eq("/api/v1/books/{id}"), anyMap(), any(), any())).thenReturn(json("{\"title\":\"Dune\"}"));
        when(readingClient.get(eq("/api/v1/internal/books/{id}/rating"), anyMap(), any(), any()))
                .thenReturn(json("{\"averageRating\":4.5,\"reviewCount\":2}"));

        mockMvc.perform(get("/api/v1/books/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.averageRating").value(4.5))
                .andExpect(jsonPath("$.reviewCount").value(2))
                .andExpect(jsonPath("$.ratingAvailable").value(true));
    }

    @Test
    void bookWithoutReviewsIsDistinguishedFromUnavailableRating() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalogClient.get(eq("/api/v1/books/{id}"), anyMap(), any(), any())).thenReturn(json("{\"title\":\"Dune\"}"));
        when(readingClient.get(eq("/api/v1/internal/books/{id}/rating"), anyMap(), any(), any()))
                .thenReturn(json("{\"averageRating\":null,\"reviewCount\":0}"))
                .thenThrow(DependencyException.unavailable(new RuntimeException("down")));

        mockMvc.perform(get("/api/v1/books/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken())))
                .andExpect(jsonPath("$.reviewCount").value(0))
                .andExpect(jsonPath("$.ratingAvailable").value(true));

        mockMvc.perform(get("/api/v1/books/" + id)
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ratingAvailable").value(false))
                .andExpect(jsonPath("$.reviewCount").isEmpty());
    }

    @Test
    void reviewsReplaceInternalUserIdWithUsername() throws Exception {
        UUID bookId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        when(readingClient.get(eq("/api/v1/books/{id}/reviews"), anyMap(), any(), any()))
                .thenReturn(json("{\"content\":[{\"id\":\"r1\",\"userId\":\"" + userId + "\",\"rating\":5,\"mine\":true}],"
                        + "\"page\":0,\"size\":20,\"totalElements\":1,\"totalPages\":1}"));
        when(userClient.get(eq("/api/v1/internal/usernames"), anyMap(), any(), any()))
                .thenReturn(json("[{\"userId\":\"" + userId + "\",\"username\":\"ana\"}]"));

        mockMvc.perform(get("/api/v1/books/" + bookId + "/reviews")
                        .header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].username").value("ana"))
                .andExpect(jsonPath("$.content[0].userId").doesNotExist())
                .andExpect(jsonPath("$.content[0].mine").value(true));
    }
}
