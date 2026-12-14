package cl.gobook.gobook_user_service.service;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import cl.gobook.gobook_user_service.entity.User;
import cl.gobook.gobook_user_service.enums.UserStatus;
import cl.gobook.gobook_user_service.repository.UserRepository;

/**
 * Resuelve la identidad interna exclusivamente desde el JWT validado
 * (iss + sub). Nunca usa identificadores enviados por el cliente.
 *
 * Si el usuario interno no existe, se crea con email null: el Access Token
 * de Cognito no incluye el correo y no se dispone de otra fuente confiable.
 * Se ejecuta fuera de transacciones de negocio para tolerar la creación
 * concurrente (UNIQUE(identity_issuer, external_subject)).
 */
@Service
public class IdentityService {

    private final UserRepository userRepository;

    public IdentityService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Usuario interno ACTIVE del token; 403 USER_NOT_ACTIVE si está suspendido o deshabilitado. */
    public User resolveActiveUser(Jwt jwt) {
        String issuer = jwt.getIssuer() == null ? null : jwt.getIssuer().toString();
        String subject = jwt.getSubject();
        if (issuer == null || subject == null || subject.isBlank()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_TOKEN", "The token has no usable identity.");
        }
        User user = userRepository.findByIdentityIssuerAndExternalSubject(issuer, subject)
                .orElseGet(() -> create(issuer, subject));
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "USER_NOT_ACTIVE", "The user is not active.");
        }
        return user;
    }

    private User create(String issuer, String subject) {
        try {
            return userRepository.saveAndFlush(new User(subject, issuer, null));
        } catch (DataIntegrityViolationException e) {
            return userRepository.findByIdentityIssuerAndExternalSubject(issuer, subject).orElseThrow(() -> e);
        }
    }
}
