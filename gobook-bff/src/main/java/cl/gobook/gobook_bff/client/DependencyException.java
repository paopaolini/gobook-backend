package cl.gobook.gobook_bff.client;

import org.springframework.http.HttpStatus;

/** Fallo al comunicarse con un microservicio interno (503, 504 o 502). */
public class DependencyException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public DependencyException(HttpStatus status, String code, String message, Throwable cause) {
        super(message, cause);
        this.status = status;
        this.code = code;
    }

    public static DependencyException unavailable(Throwable cause) {
        return new DependencyException(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "An internal service is temporarily unavailable.", cause);
    }

    public static DependencyException timeout(Throwable cause) {
        return new DependencyException(HttpStatus.GATEWAY_TIMEOUT, "DEPENDENCY_TIMEOUT",
                "An internal service did not respond in time.", cause);
    }

    public static DependencyException invalidResponse() {
        return new DependencyException(HttpStatus.BAD_GATEWAY, "DEPENDENCY_INVALID_RESPONSE",
                "An internal service returned an invalid response.", null);
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
