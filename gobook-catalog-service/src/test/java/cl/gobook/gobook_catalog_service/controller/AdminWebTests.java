package cl.gobook.gobook_catalog_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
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

import cl.gobook.gobook_catalog_service.dto.CatalogDtos.ResolveBookResponse;
import cl.gobook.gobook_catalog_service.security.SecurityConfig;
import cl.gobook.gobook_catalog_service.security.TestJwtDecoderConfig;
import cl.gobook.gobook_catalog_service.security.TestJwtFactory;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService.AdminBookResponse;
import cl.gobook.gobook_catalog_service.service.AdminCatalogService.AdminGenreResponse;
import cl.gobook.gobook_catalog_service.service.BookImportService;
import cl.gobook.gobook_catalog_service.service.ConflictException;

/** API-017 a API-020: solo ADMIN, reutilización del import y errores. */
@WebMvcTest(
        controllers = AdminController.class,
        properties = {
                "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
                "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
                "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE
        })
@Import({SecurityConfig.class, TestJwtDecoderConfig.class, ApiExceptionHandler.class})
class AdminWebTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AdminCatalogService adminService;

    @MockitoBean
    private BookImportService importService;

    private static String bearer(String token) {
        return "Bearer " + token;
    }

    private static String adminToken() {
        return TestJwtFactory.accessToken(claims -> claims.claim("cognito:groups", List.of("ADMIN")));
    }

    @Test
    void readerIsForbidden() throws Exception {
        mockMvc.perform(post("/api/v1/admin/genres").header(HttpHeaders.AUTHORIZATION, bearer(TestJwtFactory.validReaderToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(adminService, importService);
    }

    @Test
    void adminImportReusesResolveAndReturns201Or200() throws Exception {
        when(importService.resolve("OPEN_LIBRARY", "/works/OL1W"))
                .thenReturn(new ResolveBookResponse(UUID.randomUUID(), "OPEN_LIBRARY", "/works/OL1W", true))
                .thenReturn(new ResolveBookResponse(UUID.randomUUID(), "OPEN_LIBRARY", "/works/OL1W", false));
        String body = "{\"provider\":\"OPEN_LIBRARY\",\"externalId\":\"/works/OL1W\"}";

        mockMvc.perform(post("/api/v1/admin/books/import").header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/admin/books/import").header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk());
    }

    @Test
    void duplicateGenreIsConflict() throws Exception {
        when(adminService.createGenre(eq("Fantasía"), any()))
                .thenThrow(new ConflictException("GENRE_ALREADY_EXISTS", "The genre already exists."));

        mockMvc.perform(post("/api/v1/admin/genres").header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Fantasía\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("GENRE_ALREADY_EXISTS"));
    }

    @Test
    void adminCanPatchBookAndGenre() throws Exception {
        UUID bookId = UUID.randomUUID();
        UUID genreId = UUID.randomUUID();
        when(adminService.updateBook(eq(bookId), isNull(), eq("Nueva"), isNull(), isNull(), isNull()))
                .thenReturn(new AdminBookResponse(bookId, "Dune", "Nueva", 1965, List.of(), "ACTIVE"));
        when(adminService.updateGenre(eq(genreId), isNull(), isNull(), eq("INACTIVE")))
                .thenReturn(new AdminGenreResponse(genreId, "Poesía", null, "INACTIVE"));

        mockMvc.perform(patch("/api/v1/admin/books/" + bookId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"synopsis\":\"Nueva\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.synopsis").value("Nueva"));
        mockMvc.perform(patch("/api/v1/admin/genres/" + genreId).header(HttpHeaders.AUTHORIZATION, bearer(adminToken()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"INACTIVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
    }
}
