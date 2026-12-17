package cl.gobook.gobook_rabbitmq_admin_service.security;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

/**
 * Sustituye únicamente la fuente de claves públicas (JWKS de Cognito) por
 * la clave RSA local de prueba. La verificación de firma es real y la
 * cadena de validadores es la misma de producción.
 */
@TestConfiguration
public class TestJwtDecoderConfig {

    @Bean
    @Primary
    JwtDecoder testJwtDecoder(CognitoProperties cognitoProperties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withPublicKey(TestJwtFactory.trustedPublicKey())
                .build();

        decoder.setJwtValidator(CognitoJwtValidators.create(cognitoProperties));

        return decoder;
    }
}
