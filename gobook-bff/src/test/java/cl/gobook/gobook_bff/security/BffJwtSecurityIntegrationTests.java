package cl.gobook.gobook_bff.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Pruebas de seguridad del BFF con JWT firmados criptográficamente.
 * Ejercitan la cadena completa: filtro de Spring Security, verificación de
 * firma RS256, validadores goBook, conversión de autoridades y autorización.
 */
@SpringBootTest(properties = {
        "gobook.security.cognito.issuer-uri=" + TestJwtFactory.ISSUER,
        "gobook.security.cognito.client-id=" + TestJwtFactory.CLIENT_ID,
        "gobook.security.cognito.required-scope=" + TestJwtFactory.API_SCOPE,
        "gobook.security.cors.allowed-origins=http://localhost:4200"
})
@AutoConfigureMockMvc
@Import(TestJwtDecoderConfig.class)
class BffJwtSecurityIntegrationTests {

    private static final String ME = "/api/v1/security/me";
    private static final String ADMIN = "/api/v1/security/admin";

    @Autowired
    private MockMvc mockMvc;

    private ResultActions getWithToken(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private static String base64Url(String json) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    @Nested
    class Authentication {

        @Test
        void requestWithoutTokenIsRejectedWith401() throws Exception {
            mockMvc.perform(get(ME))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
        }

        @Test
        void malformedTokenIsRejectedWith401() throws Exception {
            getWithToken(ME, "not-a-jwt").andExpect(status().isUnauthorized());
        }

        @Test
        void validReaderAccessTokenIsAccepted() throws Exception {
            getWithToken(ME, TestJwtFactory.validReaderToken())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.subject").value(TestJwtFactory.SUBJECT))
                    .andExpect(jsonPath("$.roles[0]").value("READER"))
                    .andExpect(jsonPath("$.scopes").value(org.hamcrest.Matchers.hasItem("gobook-api/access")))
                    .andExpect(content().string(org.hamcrest.Matchers.not(containsString("eyJ"))));
        }

        @Test
        void requestsAreStateless() throws Exception {
            MvcResult result = getWithToken(ME, TestJwtFactory.validReaderToken())
                    .andExpect(status().isOk())
                    .andReturn();

            assertThat(result.getRequest().getSession(false)).isNull();
            assertThat(result.getResponse().getHeader(HttpHeaders.SET_COOKIE)).isNull();
        }
    }

    @Nested
    class Signature {

        @Test
        void tokenSignedByUnknownKeyIsRejected() throws Exception {
            getWithToken(ADMIN, TestJwtFactory.tokenSignedByUntrustedKey())
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void tamperedPayloadIsRejected() throws Exception {
            String[] parts = TestJwtFactory.validReaderToken().split("\\.");
            String payload = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
            String forgedPayload = payload.replace("\"READER\"", "\"ADMIN\"");

            assertThat(forgedPayload).isNotEqualTo(payload);

            String forged = parts[0] + "." + base64Url(forgedPayload) + "." + parts[2];

            getWithToken(ADMIN, forged).andExpect(status().isUnauthorized());
        }

        @Test
        void unsignedTokenWithAlgNoneIsRejected() throws Exception {
            String[] parts = TestJwtFactory.validAdminToken().split("\\.");
            String unsigned = base64Url("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." + parts[1] + ".";

            getWithToken(ADMIN, unsigned).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class Claims {

        @Test
        void expiredTokenIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .issuedAt(Instant.now().minusSeconds(7200))
                    .notBefore(Instant.now().minusSeconds(7200))
                    .expiresAt(Instant.now().minusSeconds(600)));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void tokenWithoutExpirationIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claims(map -> map.remove("exp")));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void tokenNotYetValidIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .notBefore(Instant.now().plusSeconds(600)));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void wrongIssuerIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .issuer("https://cognito-idp.us-east-1.amazonaws.com/us-east-1_OTHERPOOL"));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void missingSubjectIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claims(map -> map.remove("sub")));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void wrongClientIdIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("client_id", "another-client"));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void missingClientIdIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claims(map -> map.remove("client_id")));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void idTokenIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("token_use", "id")
                    .audience(List.of(TestJwtFactory.CLIENT_ID)));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void missingTokenUseIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claims(map -> map.remove("token_use")));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void foreignAudienceIsRejected() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .audience(List.of("another-client")));

            getWithToken(ME, token).andExpect(status().isUnauthorized());
        }

        @Test
        void matchingAudienceIsAccepted() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .audience(List.of(TestJwtFactory.CLIENT_ID)));

            getWithToken(ME, token).andExpect(status().isOk());
        }
    }

    @Nested
    class Authorization {

        @Test
        void missingApiScopeIsForbidden() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("scope", "openid email"));

            getWithToken(ME, token).andExpect(status().isForbidden());
        }

        @Test
        void similarScopeNameDoesNotGrantAccess() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("scope", "openid gobook-api/access-extra"));

            getWithToken(ME, token).andExpect(status().isForbidden());
        }

        @Test
        void readerCannotAccessAdminEndpoint() throws Exception {
            getWithToken(ADMIN, TestJwtFactory.validReaderToken())
                    .andExpect(status().isForbidden());
        }

        @Test
        void adminCanAccessAdminEndpoint() throws Exception {
            getWithToken(ADMIN, TestJwtFactory.validAdminToken())
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.subject").value(TestJwtFactory.SUBJECT));
        }

        @Test
        void adminWithoutApiScopeCannotAccessAdminEndpoint() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("cognito:groups", List.of("ADMIN"))
                    .claim("scope", "openid email"));

            getWithToken(ADMIN, token).andExpect(status().isForbidden());
        }

        @Test
        void unknownOrMiscasedGroupsDoNotGrantAdmin() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("cognito:groups", List.of("admin", "SUPERADMIN", "ROLE_ADMIN")));

            getWithToken(ADMIN, token).andExpect(status().isForbidden());
        }

        @Test
        void groupsClaimAsStringDoesNotGrantAdmin() throws Exception {
            String token = TestJwtFactory.accessToken(claims -> claims
                    .claim("cognito:groups", "ADMIN"));

            getWithToken(ADMIN, token).andExpect(status().isForbidden());
        }

        @Test
        void unmappedRouteIsDeniedByDefault() throws Exception {
            getWithToken("/internal/anything", TestJwtFactory.validAdminToken())
                    .andExpect(status().isForbidden());
        }

        @Test
        void unmappedRouteWithoutTokenRequiresAuthentication() throws Exception {
            mockMvc.perform(get("/internal/anything"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        void nonHealthActuatorEndpointsAreNotPublic() throws Exception {
            mockMvc.perform(get("/actuator/env"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    class Infrastructure {

        @Test
        void healthCheckIsPublicWithoutDetails() throws Exception {
            mockMvc.perform(get("/actuator/health"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("UP"))
                    .andExpect(jsonPath("$.components").doesNotExist())
                    .andExpect(jsonPath("$.details").doesNotExist());
        }

        @Test
        void corsPreflightFromAngularIsAllowed() throws Exception {
            mockMvc.perform(options(ME)
                            .header(HttpHeaders.ORIGIN, "http://localhost:4200")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization"))
                    .andExpect(status().isOk())
                    .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:4200"));
        }

        @Test
        void corsPreflightFromUnknownOriginIsRejected() throws Exception {
            mockMvc.perform(options(ME)
                            .header(HttpHeaders.ORIGIN, "http://localhost:4200.evil.com")
                            .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                    .andExpect(status().isForbidden())
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
        }
    }
}
