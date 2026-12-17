package cl.gobook.gobook_rabbitmq_admin_service.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuración pública del User Pool de Amazon Cognito.
 *
 * Los valores no son secretos (issuer, client_id y scope), pero se
 * externalizan para poder cambiarlos por entorno mediante variables.
 */
@ConfigurationProperties(prefix = "gobook.security.cognito")
public record CognitoProperties(
        String issuerUri,
        String clientId,
        String requiredScope) {

    public CognitoProperties {
        requireText(issuerUri, "issuer-uri");
        requireText(clientId, "client-id");
        requireText(requiredScope, "required-scope");
    }

    /** Endpoint JWKS publicado por Cognito para el User Pool. */
    public String jwkSetUri() {
        return issuerUri + "/.well-known/jwks.json";
    }

    /** Autoridad de Spring Security que representa el scope requerido. */
    public String requiredScopeAuthority() {
        return "SCOPE_" + requiredScope;
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Missing configuration: gobook.security.cognito." + name);
        }
    }
}
