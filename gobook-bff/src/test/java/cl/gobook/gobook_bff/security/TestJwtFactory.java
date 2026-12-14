package cl.gobook.gobook_bff.security;

import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;

import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

/**
 * Emite JWT firmados con claves RSA generadas en memoria para las pruebas.
 *
 * - TRUSTED: clave cuyo componente público usa el JwtDecoder de prueba.
 * - UNTRUSTED: clave ajena, para comprobar el rechazo de firmas inválidas.
 *
 * Las claves solo existen durante la ejecución de las pruebas; no se
 * persisten ni corresponden a Cognito.
 */
public final class TestJwtFactory {

    public static final String ISSUER =
            "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_TESTPOOL";
    public static final String CLIENT_ID = "test-client-id";
    public static final String API_SCOPE = "gobook-api/access";
    public static final String SUBJECT = "11111111-2222-3333-4444-555555555555";

    private static final RSAKey TRUSTED_KEY = generateKey("trusted-test-key");
    private static final RSAKey UNTRUSTED_KEY = generateKey("untrusted-test-key");

    private TestJwtFactory() {
    }

    public static RSAPublicKey trustedPublicKey() {
        try {
            return TRUSTED_KEY.toRSAPublicKey();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Access Token válido de un READER; el customizer permite alterar claims. */
    public static String accessToken(Consumer<JwtClaimsSet.Builder> customizer) {
        return sign(TRUSTED_KEY, customizer);
    }

    public static String validReaderToken() {
        return accessToken(claims -> { });
    }

    public static String validAdminToken() {
        return accessToken(claims -> claims.claim("cognito:groups", List.of("ADMIN")));
    }

    public static String tokenSignedByUntrustedKey() {
        return sign(UNTRUSTED_KEY, claims -> claims.claim("cognito:groups", List.of("ADMIN")));
    }

    private static String sign(RSAKey key, Consumer<JwtClaimsSet.Builder> customizer) {
        Instant now = Instant.now();

        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .subject(SUBJECT)
                .issuedAt(now)
                .notBefore(now.minusSeconds(5))
                .expiresAt(now.plusSeconds(3600))
                .id(UUID.randomUUID().toString())
                .claim("token_use", "access")
                .claim("client_id", CLIENT_ID)
                .claim("scope", "openid email " + API_SCOPE)
                .claim("cognito:groups", List.of("READER"));

        customizer.accept(claims);

        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)));
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();

        return encoder.encode(JwtEncoderParameters.from(header, claims.build())).getTokenValue();
    }

    private static RSAKey generateKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }
}
