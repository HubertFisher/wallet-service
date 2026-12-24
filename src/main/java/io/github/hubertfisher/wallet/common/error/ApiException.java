package io.github.hubertfisher.wallet.common.error;

/** Ожидаемая ошибка, о которой нужно сообщить клиенту. */
public class ApiException extends RuntimeException {

    private final ErrorCode code;

    public ApiException(ErrorCode code) {
        super(code.detail());
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
