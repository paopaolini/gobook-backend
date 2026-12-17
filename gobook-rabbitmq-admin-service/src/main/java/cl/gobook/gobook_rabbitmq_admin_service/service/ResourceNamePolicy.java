package cl.gobook.gobook_rabbitmq_admin_service.service;

import java.util.List;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import cl.gobook.gobook_rabbitmq_admin_service.config.AdminProperties;

/**
 * Política de nombres administrables (segunda capa, además de JWT/ADMIN y de
 * los permisos del broker): solo gobook.*, nunca amq.*, el exchange por
 * defecto ni los recursos esenciales de los dominios protegidos.
 */
@Component
public class ResourceNamePolicy {

    private final Pattern allowed;
    private final int maxLength;
    private final List<String> protectedPrefixes;

    public ResourceNamePolicy(AdminProperties properties) {
        this.allowed = Pattern.compile(properties.allowedNamePattern());
        this.maxLength = properties.maxNameLength();
        this.protectedPrefixes = List.copyOf(properties.protectedPrefixes());
    }

    /** Lanza 400 si el formato es inválido y 403 si el recurso está protegido. */
    public void requireManageable(String name) {
        if (name == null || name.isBlank() || name.length() > maxLength || !allowed.matcher(name).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_RESOURCE_NAME",
                    "Resource names must match gobook.<segment>[.<segment>] and have at most " + maxLength
                            + " characters.");
        }
        if (isProtected(name)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "PROTECTED_RESOURCE",
                    "The resource belongs to a protected messaging domain.");
        }
    }

    public boolean isProtected(String name) {
        return protectedPrefixes.stream().anyMatch(p -> name.equals(p) || name.startsWith(p + "."));
    }
}
