package io.github.hubertfisher.wallet.common.client;

import io.github.hubertfisher.wallet.common.error.ApiException;
import io.github.hubertfisher.wallet.common.error.ErrorCode;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves {@link CurrentClient} parameters from the {@code X-Client-Id} header.
 *
 * <p>The header is trusted as is, so this is suitable for local development only and must be
 * replaced with real authentication before deployment.
 */
class CurrentClientArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String HEADER = "X-Client-Id";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentClient.class)
                && parameter.getParameterType() == UUID.class;
    }

    @Override
    public UUID resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest request,
            WebDataBinderFactory binderFactory) {
        var value = request.getHeader(HEADER);
        if (value == null) {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.UNAUTHORIZED);
        }
    }
}
