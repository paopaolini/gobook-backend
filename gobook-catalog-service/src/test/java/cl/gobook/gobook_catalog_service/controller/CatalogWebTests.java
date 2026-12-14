package cl.gobook.gobook_catalog_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.BookDetailResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.GenreResponse;
import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.provider.ExternalProviderUnavailableException;
import cl.gobook.gobook_catalog_service.security.SecurityConfig;
import cl.gobook.gobook_catalog_service.security.TestJwtDecoderConfig;
import cl.gobook.gobook_catalog_service.security.TestJwtFactory;
import cl.gobook.gobook_catalog_service.service.BookImportService;
import cl.gobook.gobook_catalog_service.service.BookNotFoundException;
import cl.gobook.gobook_catalog_service.service.CatalogService;

/** Contratos HTTP, autorización y errores de API-005 a API-009. */
@WebMvcTest(
        controllers = {BookController.class, GenreController.class},
        properties = {
                "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
                "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
                "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE
        })
@Import({SecurityConfig.class, TestJwtDecoderConfig.class, ApiExceptionHandler.class})
class CatalogWebTests {

    private static final String WORK = "/works/OL45883W";
    private static final String RESOLVE_BODY = "{\"provider\":\"OPEN_LIBRARY\",\"externalId\":\"" + WORK + "\"}";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CatalogService catalogService;

    @MockitoBean
    private BookImportService bookImportService;

    private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private static String tokenWithGroups(List<String> groups) {
        return TestJwtFactory.accessToken(claims -> claims.claim("cognito:groups", groups));
    }

    @Test
    void genresRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/genres")).andExpect(status().isUnauthorized());
    }

    @Test
    void readerCanListGenres() throws Exception {
        when(catalogService.listGenres()).thenReturn(List.of(new GenreResponse(UUID.randomUUID(), "Fantasía", null)));

        mockMvc.perform(withToken(get("/api/v1/genres"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Fantasía"));
    }

    @Test
    void adminCanReadCatalog() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/genres"), tokenWithGroups(List.of("ADMIN"))))
                .andExpect(status().isOk());
    }

    @Test
    void userWithoutRoleIsForbidden() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/books"), tokenWithGroups(List.of())))
                .andExpect(status().isForbidden());
        mockMvc.perform(withToken(post("/api/v1/books/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVE_BODY), tokenWithGroups(List.of("UNKNOWN"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void tokenWithoutScopeIsForbidden() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims.claim("scope", "openid email"));

        mockMvc.perform(withToken(get("/api/v1/books"), token)).andExpect(status().isForbidden());
    }

    @Test
    void readerCanImportAndRepeatedResolveReturns200() throws Exception {
        UUID bookId = UUID.randomUUID();
        when(bookImportService.resolve("OPEN_LIBRARY", WORK))
                .thenReturn(new ResolveBookResponse(bookId, "OPEN_LIBRARY", WORK, true))
                .thenReturn(new ResolveBookResponse(bookId, "OPEN_LIBRARY", WORK, false));

        mockMvc.perform(withToken(post("/api/v1/books/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVE_BODY), TestJwtFactory.validReaderToken()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.bookId").value(bookId.toString()))
                .andExpect(jsonPath("$.created").value(true));
        mockMvc.perform(withToken(post("/api/v1/books/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVE_BODY), TestJwtFactory.validReaderToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(false));
    }

    @Test
    void resolveWithMissingFieldsIsBadRequest() throws Exception {
        mockMvc.perform(withToken(post("/api/v1/books/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"OPEN_LIBRARY\"}"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void providerFailureIs503WithCode() throws Exception {
        when(bookImportService.resolve(any(), any())).thenThrow(new ExternalProviderUnavailableException("down"));

        mockMvc.perform(withToken(post("/api/v1/books/resolve").contentType(MediaType.APPLICATION_JSON)
                        .content(RESOLVE_BODY), TestJwtFactory.validReaderToken()))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("EXTERNAL_PROVIDER_UNAVAILABLE"));
    }

    @Test
    void unknownBookIs404AndInvalidIdIs400() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalogService.getBook(id)).thenThrow(new BookNotFoundException());

        mockMvc.perform(withToken(get("/api/v1/books/" + id), TestJwtFactory.validReaderToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("BOOK_NOT_FOUND"));
        mockMvc.perform(withToken(get("/api/v1/books/not-a-uuid"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bookDetailIsReturned() throws Exception {
        UUID id = UUID.randomUUID();
        when(catalogService.getBook(id)).thenReturn(new BookDetailResponse(id, "Dune", null, 1965,
                List.of(), List.of(), List.of(), List.of(), null, 0));

        mockMvc.perform(withToken(get("/api/v1/books/" + id), TestJwtFactory.validReaderToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Dune"))
                .andExpect(jsonPath("$.averageRating").isEmpty());
    }

    @Test
    void invalidPaginationIsBadRequest() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/books").param("size", "500"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));
        mockMvc.perform(withToken(get("/api/v1/books").param("sort", "password"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void searchDelegatesToService() throws Exception {
        mockMvc.perform(withToken(get("/api/v1/books/search").param("title", "Dune"), TestJwtFactory.validReaderToken()))
                .andExpect(status().isOk());
        org.mockito.Mockito.verify(catalogService).search(eq("Dune"), eq(null), eq(0), eq(20));
    }
}
