package cl.gobook.gobook_rabbitmq_admin_service.security;

import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;

/**
 * Cadena completa de validadores aplicada a cada Access Token.
 *
 * Se utiliza tanto en producción como en las pruebas, de modo que las
 * pruebas ejercitan exactamente las mismas reglas.
 */
public final class CognitoJwtValidators {

    private CognitoJwtValidators() {
    }

    public static OAuth2TokenValidator<Jwt> create(CognitoProperties properties) {
        return new DelegatingOAuth2TokenValidator<>(
                // Timestamp (exp, nbf) + issuer exacto.
                JwtValidators.createDefaultWithIssuer(properties.issuerUri()),
                new CognitoAccessTokenValidator(properties.clientId()));
    }
}
