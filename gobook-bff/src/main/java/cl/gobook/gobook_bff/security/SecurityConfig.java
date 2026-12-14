package cl.gobook.gobook_bff.security;

import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAnyRole;
import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAuthority;
import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasRole;
import static org.springframework.security.authorization.AuthorizationManagers.allOf;

import java.util.List;

import jakarta.servlet.DispatcherType;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * Seguridad del BFF como OAuth2 Resource Server de Amazon Cognito.
 *
 * - Sesiones stateless; sin CSRF (API con Bearer Token, sin cookies).
 * - Health check público sin detalles.
 * - /api/v1/** requiere el scope gobook-api/access.
 * - /api/v1/security/admin requiere además ROLE_ADMIN.
 * - Catálogo, perfil, biblioteca y reseñas (/api/v1/books/**, /api/v1/genres,
 *   /api/v1/me/**, /api/v1/reviews/**) requieren además ROLE_READER o ROLE_ADMIN.
 * - Administración (/api/v1/admin/**) requiere ROLE_ADMIN.
 * - /api/v1/internal/** se deniega siempre (solo comunicación entre servicios).
 * - Cualquier otra ruta se deniega (política restrictiva por defecto).
 * - 401 ante token ausente o inválido; 403 ante permisos insuficientes.
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties({CognitoProperties.class, CorsProperties.class})
public class SecurityConfig {

    static final String ADMIN_ROLE = "ADMIN";
    static final String READER_ROLE = "READER";

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CognitoProperties cognitoProperties,
            JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {

        String requiredScope = cognitoProperties.requiredScopeAuthority();

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(Customizer.withDefaults())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/api/v1/security/admin")
                        .access(allOf(hasAuthority(requiredScope), hasRole(ADMIN_ROLE)))
                        // Endpoints internos de los microservicios: nunca expuestos por el BFF.
                        .requestMatchers("/api/v1/internal/**").denyAll()
                        .requestMatchers("/api/v1/admin/**")
                        .access(allOf(hasAuthority(requiredScope), hasRole(ADMIN_ROLE)))
                        .requestMatchers("/api/v1/books", "/api/v1/books/**", "/api/v1/genres",
                                "/api/v1/me/**", "/api/v1/reviews/**")
                        .access(allOf(hasAuthority(requiredScope), hasAnyRole(READER_ROLE, ADMIN_ROLE)))
                        .requestMatchers("/api/v1/**").hasAuthority(requiredScope)
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)));

        return http.build();
    }

    /**
     * Decodificador con verificación criptográfica de firma (RS256) mediante
     * las claves públicas JWKS de Cognito y la cadena de validadores goBook.
     */
    @Bean
    JwtDecoder jwtDecoder(CognitoProperties cognitoProperties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withJwkSetUri(cognitoProperties.jwkSetUri())
                .build();

        decoder.setJwtValidator(CognitoJwtValidators.create(cognitoProperties));

        return decoder;
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new CognitoAuthoritiesConverter());
        converter.setPrincipalClaimName("sub");
        return converter;
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(CorsProperties corsProperties) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(corsProperties.allowedOrigins());
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        configuration.setAllowCredentials(false);
        configuration.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }
}
