package cl.gobook.gobook_user_service.security;

import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAnyRole;
import static org.springframework.security.authorization.AuthorityAuthorizationManager.hasAuthority;
import static org.springframework.security.authorization.AuthorizationManagers.allOf;

import jakarta.servlet.DispatcherType;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Seguridad del microservicio como OAuth2 Resource Server de Amazon Cognito.
 *
 * - Sesiones stateless; sin CSRF (API con Bearer Token, sin cookies).
 * - Sin CORS: servicio interno, no consumido directamente por el navegador.
 * - Health check público sin detalles.
 * - /api/** requiere el scope gobook-api/access.
 * - Cualquier otra ruta se deniega (política restrictiva por defecto).
 * - 401 ante token ausente o inválido; 403 ante permisos insuficientes.
 *
 * Sprints 6-7: /api/** exige además el rol READER o ADMIN. Los endpoints
 * /api/v1/internal/** solo los consumen otros servicios (no los expone el BFF).
 */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(CognitoProperties.class)
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            CognitoProperties cognitoProperties,
            JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {

        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(AbstractHttpConfigurer::disable)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .requestMatchers("/api/**").access(allOf(
                                hasAuthority(cognitoProperties.requiredScopeAuthority()),
                                hasAnyRole("READER", "ADMIN")))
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
}
