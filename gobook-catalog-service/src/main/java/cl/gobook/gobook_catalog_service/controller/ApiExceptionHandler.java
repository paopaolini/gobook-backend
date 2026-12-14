package cl.gobook.gobook_catalog_service.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import cl.gobook.gobook_catalog_service.provider.ExternalProviderUnavailableException;
import cl.gobook.gobook_catalog_service.provider.ExternalWorkNotFoundException;
import cl.gobook.gobook_catalog_service.service.BookNotFoundException;
import cl.gobook.gobook_catalog_service.service.InvalidRequestException;

/**
 * Errores en formato Problem Details con un código interno (API-CONTRACTS §17).
 * Las excepciones estándar de Spring MVC (validación, tipos, cuerpo ilegible)
 * se resuelven en ResponseEntityExceptionHandler. Nunca se exponen trazas.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BookNotFoundException.class)
    ProblemDetail bookNotFound(BookNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Book not found.", "BOOK_NOT_FOUND");
    }

    @ExceptionHandler(ExternalWorkNotFoundException.class)
    ProblemDetail externalWorkNotFound(ExternalWorkNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "The external work does not exist.", "BOOK_NOT_FOUND");
    }

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalidRequest(InvalidRequestException e) {
        return problem(HttpStatus.BAD_REQUEST, e.getMessage(), "INVALID_REQUEST");
    }

    @ExceptionHandler(cl.gobook.gobook_catalog_service.service.ConflictException.class)
    ProblemDetail conflict(cl.gobook.gobook_catalog_service.service.ConflictException e) {
        return problem(HttpStatus.CONFLICT, e.getMessage(), e.code());
    }

    @ExceptionHandler(cl.gobook.gobook_catalog_service.service.GenreNotFoundException.class)
    ProblemDetail genreNotFound(cl.gobook.gobook_catalog_service.service.GenreNotFoundException e) {
        return problem(HttpStatus.NOT_FOUND, "Genre not found.", "GENRE_NOT_FOUND");
    }

    @ExceptionHandler(ExternalProviderUnavailableException.class)
    ProblemDetail providerUnavailable(ExternalProviderUnavailableException e) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE,
                "The external book provider is temporarily unavailable.", "EXTERNAL_PROVIDER_UNAVAILABLE");
    }

    static ProblemDetail problem(HttpStatusCode status, String detail, String code) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setProperty("code", code);
        return problem;
    }
}
