package cl.gobook.gobook_rabbitmq_admin_service.security;

import java.util.List;

import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2ErrorCodes;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Validaciones específicas de los Access Tokens de Amazon Cognito.
 *
 * Complementa la validación estándar (firma, issuer, exp/nbf):
 * - sub presente.
 * - exp presente (no se aceptan tokens sin expiración).
 * - token_use igual a "access" (rechaza ID Tokens).
 * - client_id igual al App Client autorizado.
 * - aud, si existe, debe contener el App Client autorizado.
 *   Los Access Tokens de Cognito normalmente no incluyen aud.
 *
 * Los mensajes de error son genéricos para no revelar información.
 */
public class CognitoAccessTokenValidator implements OAuth2TokenValidator<Jwt> {

    static final String TOKEN_USE_CLAIM = "token_use";
    static final String CLIENT_ID_CLAIM = "client_id";
    static final String ACCESS_TOKEN_USE = "access";

    private final String clientId;

    public CognitoAccessTokenValidator(String clientId) {
        this.clientId = clientId;
    }

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {

        String subject = jwt.getSubject();
        if (subject == null || subject.isBlank()) {
            return failure("Missing subject");
        }

        if (jwt.getExpiresAt() == null) {
            return failure("Missing expiration");
        }

        if (!ACCESS_TOKEN_USE.equals(jwt.getClaimAsString(TOKEN_USE_CLAIM))) {
            return failure("Invalid token_use");
        }

        if (!clientId.equals(jwt.getClaimAsString(CLIENT_ID_CLAIM))) {
            return failure("Invalid client");
        }

        List<String> audience = jwt.getAudience();
        if (audience != null && !audience.isEmpty() && !audience.contains(clientId)) {
            return failure("Invalid audience");
        }

        return OAuth2TokenValidatorResult.success();
    }

    private static OAuth2TokenValidatorResult failure(String description) {
        return OAuth2TokenValidatorResult.failure(
                new OAuth2Error(OAuth2ErrorCodes.INVALID_TOKEN, description, null));
    }
}
