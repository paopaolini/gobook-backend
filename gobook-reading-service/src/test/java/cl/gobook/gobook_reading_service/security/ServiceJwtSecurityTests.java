package cl.gobook.gobook_reading_service.security;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pruebas de seguridad del microservicio con JWT firmados con RSA local.
 * Usa un slice web (sin base de datos) y un endpoint exclusivo de pruebas.
 */
@WebMvcTest(
        controllers = ServiceJwtSecurityTests.ProbeController.class,
        properties = {
                "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
                "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
                "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE
        })
@Import({SecurityConfig.class, TestJwtDecoderConfig.class, ServiceJwtSecurityTests.ProbeController.class})
class ServiceJwtSecurityTests {

    private static final String PROBE = "/api/v1/test-probe";

    /** Endpoint presente solo en las pruebas. */
    @RestController
    static class ProbeController {
        @GetMapping(PROBE)
        String probe() {
            return "ok";
        }

        @GetMapping("/internal/test-probe")
        String internal() {
            return "ok";
        }
    }

    @Autowired
    private MockMvc mockMvc;

    private ResultActions getWithToken(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    @Test
    void requestWithoutTokenIsRejectedWith401() throws Exception {
        mockMvc.perform(get(PROBE))
                .andExpect(status().isUnauthorized())
                .andExpect(header().exists(HttpHeaders.WWW_AUTHENTICATE));
    }

    @Test
    void validAccessTokenIsAccepted() throws Exception {
        getWithToken(PROBE, TestJwtFactory.validReaderToken()).andExpect(status().isOk());
    }

    @Test
    void tokenSignedByUnknownKeyIsRejected() throws Exception {
        getWithToken(PROBE, TestJwtFactory.tokenSignedByUntrustedKey())
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredTokenIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims
                .issuedAt(Instant.now().minusSeconds(7200))
                .notBefore(Instant.now().minusSeconds(7200))
                .expiresAt(Instant.now().minusSeconds(600)));

        getWithToken(PROBE, token).andExpect(status().isUnauthorized());
    }

    @Test
    void tokenWithoutExpirationIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims.claims(map -> map.remove("exp")));

        getWithToken(PROBE, token).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongIssuerIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims
                .issuer("https://cognito-idp.us-east-1.amazonaws.com/us-east-1_OTHERPOOL"));

        getWithToken(PROBE, token).andExpect(status().isUnauthorized());
    }

    @Test
    void wrongClientIdIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims.claim("client_id", "another-client"));

        getWithToken(PROBE, token).andExpect(status().isUnauthorized());
    }

    @Test
    void idTokenIsRejected() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims
                .claim("token_use", "id")
                .audience(List.of(TestJwtFactory.CLIENT_ID)));

        getWithToken(PROBE, token).andExpect(status().isUnauthorized());
    }

    @Test
    void missingApiScopeIsForbidden() throws Exception {
        String token = TestJwtFactory.accessToken(claims -> claims.claim("scope", "openid email"));

        getWithToken(PROBE, token).andExpect(status().isForbidden());
    }

    @Test
    void routesOutsideApiAreDeniedByDefault() throws Exception {
        getWithToken("/internal/test-probe", TestJwtFactory.validReaderToken())
                .andExpect(status().isForbidden());
    }
}
