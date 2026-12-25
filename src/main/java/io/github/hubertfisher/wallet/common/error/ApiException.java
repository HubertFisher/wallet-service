package io.github.hubertfisher.wallet.common.error;

/** Signals an expected failure that is reported to the client with the given {@link ErrorCode}. */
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
