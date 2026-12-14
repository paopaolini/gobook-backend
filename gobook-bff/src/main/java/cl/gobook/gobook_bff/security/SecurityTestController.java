package cl.gobook.gobook_bff.security;

import java.time.Instant;
import java.util.List;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Endpoints TEMPORALES para verificar la seguridad JWT del BFF.
 * No constituyen funcionalidades de negocio. Nunca devuelven el token.
 */
@RestController
@RequestMapping("/api/v1/security")
public class SecurityTestController {

    public record SecurityIdentityResponse(
            String subject,
            List<String> roles,
            List<String> scopes,
            Instant expiresAt) {
    }

    public record AdminAccessResponse(String message, String subject) {
    }

    /** Requiere Access Token válido y scope gobook-api/access. */
    @GetMapping("/me")
    public SecurityIdentityResponse me(JwtAuthenticationToken authentication) {
        return new SecurityIdentityResponse(
                authentication.getToken().getSubject(),
                authoritiesWithPrefix(authentication, "ROLE_"),
                authoritiesWithPrefix(authentication, "SCOPE_"),
                authentication.getToken().getExpiresAt());
    }

    /** Requiere además el rol ADMIN. */
    @GetMapping("/admin")
    public AdminAccessResponse admin(JwtAuthenticationToken authentication) {
        return new AdminAccessResponse(
                "Administrative access granted",
                authentication.getToken().getSubject());
    }

    private static List<String> authoritiesWithPrefix(
            JwtAuthenticationToken authentication, String prefix) {
        return authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(authority -> authority.startsWith(prefix))
                .map(authority -> authority.substring(prefix.length()))
                .toList();
    }
}
