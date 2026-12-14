package cl.gobook.gobook_bff.catalog;

import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import cl.gobook.gobook_bff.client.DependencyException;

/** Errores del BFF en formato Problem Details, sin detalles internos. */
@RestControllerAdvice
public class BffExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(DependencyException.class)
    ResponseEntity<ProblemDetail> dependency(DependencyException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(e.status(), e.getMessage());
        problem.setProperty("code", e.code());
        return ResponseEntity.status(e.status()).body(problem);
    }
}
