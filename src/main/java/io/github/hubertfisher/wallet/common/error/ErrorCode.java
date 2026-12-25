package io.github.hubertfisher.wallet.common.error;

import org.springframework.http.HttpStatus;

/** Error codes of the public API, see {@code docs/api.md}. */
public enum ErrorCode {

    VALIDATION_ERROR(HttpStatus.BAD_REQUEST, "Запрос содержит неверные данные"),
    SAME_ACCOUNT(HttpStatus.BAD_REQUEST, "Счета отправителя и получателя совпадают"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Клиент не определён"),
    ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "Счёт не найден"),
    RECIPIENT_NOT_FOUND(HttpStatus.NOT_FOUND, "Счёт получателя не найден"),
    INSUFFICIENT_FUNDS(HttpStatus.CONFLICT, "Недостаточно средств на счёте"),
    ACCOUNT_BLOCKED(HttpStatus.CONFLICT, "Счёт заблокирован"),
    ACCOUNT_LIMIT_REACHED(HttpStatus.CONFLICT, "Достигнут лимит счетов"),
    IDEMPOTENCY_KEY_REUSED(HttpStatus.UNPROCESSABLE_CONTENT, "Ключ запроса уже использован с другими данными"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Внутренняя ошибка сервиса");

    private final HttpStatus status;
    private final String detail;

    ErrorCode(HttpStatus status, String detail) {
        this.status = status;
        this.detail = detail;
    }

    public HttpStatus status() {
        return status;
    }

    public String detail() {
        return detail;
    }
}
