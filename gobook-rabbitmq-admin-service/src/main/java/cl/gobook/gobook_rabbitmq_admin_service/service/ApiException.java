package cl.gobook.gobook_rabbitmq_admin_service.service;

import org.springframework.http.HttpStatus;

/** Error de negocio con estado HTTP y código interno (Problem Details). */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
