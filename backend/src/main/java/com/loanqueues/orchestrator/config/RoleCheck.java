package com.loanqueues.orchestrator.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Enforces {@link RequiresRole}. */
@Configuration
public class RoleCheck implements WebMvcConfigurer, HandlerInterceptor {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        RequiresRole required =
                handler instanceof HandlerMethod method ? method.getMethodAnnotation(RequiresRole.class) : null;
        if (required != null && !Arrays.asList(required.value()).contains(request.getHeader("X-Role"))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "Requires X-Role: " + String.join(" or ", required.value()));
        }
        return true;
    }
}
