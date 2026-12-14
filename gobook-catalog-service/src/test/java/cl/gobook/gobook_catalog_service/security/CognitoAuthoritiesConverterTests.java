package cl.gobook.gobook_catalog_service.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

class CognitoAuthoritiesConverterTests {

    private final CognitoAuthoritiesConverter converter = new CognitoAuthoritiesConverter();

    private List<String> authorities(Consumer<Jwt.Builder> customizer) {
        Jwt.Builder builder = Jwt.withTokenValue("token")
                .header("alg", "RS256")
                .subject("user")
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60));

        customizer.accept(builder);

        Collection<GrantedAuthority> result = converter.convert(builder.build());
        return result.stream().map(GrantedAuthority::getAuthority).toList();
    }

    @Test
    void mapsScopesAndReaderRole() {
        assertThat(authorities(jwt -> jwt
                .claim("scope", "openid gobook-api/access")
                .claim("cognito:groups", List.of("READER"))))
                .containsExactlyInAnyOrder("SCOPE_openid", "SCOPE_gobook-api/access", "ROLE_READER");
    }

    @Test
    void mapsBothKnownRoles() {
        assertThat(authorities(jwt -> jwt.claim("cognito:groups", List.of("READER", "ADMIN"))))
                .contains("ROLE_READER", "ROLE_ADMIN");
    }

    @Test
    void ignoresUnknownGroups() {
        assertThat(authorities(jwt -> jwt.claim("cognito:groups", List.of("admin", "OTHER", "ROLE_ADMIN"))))
                .noneMatch(authority -> authority.startsWith("ROLE_"));
    }

    @Test
    void ignoresMalformedGroupsClaim() {
        assertThat(authorities(jwt -> jwt.claim("cognito:groups", "ADMIN")))
                .noneMatch(authority -> authority.startsWith("ROLE_"));
    }

    @Test
    void returnsNoRolesWhenGroupsAreMissing() {
        assertThat(authorities(jwt -> jwt.claim("scope", "openid")))
                .containsExactly("SCOPE_openid");
    }
}
