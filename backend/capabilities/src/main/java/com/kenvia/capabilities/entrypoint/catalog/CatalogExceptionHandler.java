package com.kenvia.capabilities.entrypoint.catalog;

import com.kenvia.capabilities.entrypoint.ordering.OrderController;
import com.kenvia.capabilities.core.exception.CatalogException;
import com.kenvia.capabilities.core.exception.CatalogForbiddenException;
import com.kenvia.capabilities.core.exception.CatalogNotFoundException;
import com.kenvia.capabilities.core.exception.OrderingConflictException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps catalog business errors to problem details (pt-BR messages). */
@RestControllerAdvice(basePackageClasses = {CatalogController.class, OrderController.class})
public class CatalogExceptionHandler {

    @ExceptionHandler(CatalogException.class)
    public ProblemDetail handle(CatalogException ex) {
        HttpStatus status = switch (ex) {
            case CatalogNotFoundException ignored -> HttpStatus.NOT_FOUND;
            case CatalogForbiddenException ignored -> HttpStatus.FORBIDDEN;
            case OrderingConflictException ignored -> HttpStatus.CONFLICT;
            default -> HttpStatus.BAD_REQUEST;
        };
        return ProblemDetail.forStatusAndDetail(status, ex.getMessage());
    }
}
