package io.github.hubertfisher.wallet.common.error;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Приводит все ошибки к формату Problem Details с полем {@code code}. */
@RestControllerAdvice
class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ProblemDetail handleApiException(ApiException ex, HttpServletRequest request) {
        return problem(ex.code(), request);
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Непредвиденная ошибка", ex);
        return problem(ErrorCode.INTERNAL_ERROR, request);
    }

    /** Сюда приходят ошибки самого Spring MVC: неверный JSON, валидация, неизвестный путь. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        var servletRequest = ((ServletWebRequest) request).getRequest();
        ProblemDetail problem;
        if (status.isSameCodeAs(HttpStatus.BAD_REQUEST)) {
            problem = problem(ErrorCode.VALIDATION_ERROR, servletRequest);
        } else if (status.is5xxServerError()) {
            log.error("Ошибка обработки запроса", ex);
            problem = problem(ErrorCode.INTERNAL_ERROR, servletRequest);
        } else {
            problem = problem(ProblemDetail.forStatus(status), HttpStatus.valueOf(status.value()).name(), servletRequest);
        }
        return super.handleExceptionInternal(ex, problem, headers, HttpStatusCode.valueOf(problem.getStatus()), request);
    }

    private static ProblemDetail problem(ErrorCode code, HttpServletRequest request) {
        return problem(ProblemDetail.forStatusAndDetail(code.status(), code.detail()), code.name(), request);
    }

    private static ProblemDetail problem(ProblemDetail problem, String code, HttpServletRequest request) {
        // Контракт обещает type и instance, поэтому задаём их явно
        problem.setType(URI.create("about:blank"));
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("code", code);
        return problem;
    }
}
