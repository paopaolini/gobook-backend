package cl.gobook.gobook_rabbitmq_admin_service.security;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Convierte los claims del Access Token en autoridades de Spring Security:
 * - scope            -> SCOPE_xxx (p. ej. SCOPE_gobook-api/access).
 * - cognito:groups   -> ROLE_READER / ROLE_ADMIN.
 *
 * Solo se reconocen los grupos conocidos de goBook; los grupos
 * desconocidos o un claim mal formado no conceden permisos.
 */
public class CognitoAuthoritiesConverter
        implements Converter<Jwt, Collection<GrantedAuthority>> {

    static final String GROUPS_CLAIM = "cognito:groups";

    private static final Set<String> KNOWN_ROLES = Set.of("READER", "ADMIN");

    private final JwtGrantedAuthoritiesConverter scopeConverter =
            new JwtGrantedAuthoritiesConverter();

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {

        Set<GrantedAuthority> authorities = new LinkedHashSet<>(scopeConverter.convert(jwt));

        if (jwt.getClaims().get(GROUPS_CLAIM) instanceof Collection<?> groups) {
            for (Object group : groups) {
                if (group instanceof String name && KNOWN_ROLES.contains(name)) {
                    authorities.add(new SimpleGrantedAuthority("ROLE_" + name));
                }
            }
        }

        return authorities;
    }
}
