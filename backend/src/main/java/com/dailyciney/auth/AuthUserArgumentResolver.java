package com.dailyciney.auth;

import com.dailyciney.model.AppUser;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/** Resolves {@code @AuthUser AppUser user} controller parameters from the session cookie. */
@Component
public class AuthUserArgumentResolver implements HandlerMethodArgumentResolver {

    private final AuthService authService;

    public AuthUserArgumentResolver(AuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(AuthUser.class) && AppUser.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        AuthUser annotation = parameter.getParameterAnnotation(AuthUser.class);
        AppUser user = request == null ? null : authService.currentUser(request).orElse(null);
        if (user == null && annotation != null && annotation.required()) {
            throw ApiException.unauthorized();
        }
        return user;
    }
}
