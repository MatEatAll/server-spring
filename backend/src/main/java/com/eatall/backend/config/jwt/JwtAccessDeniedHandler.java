package com.eatall.backend.config.jwt;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.config.metrics.ApiResultAttributes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class JwtAccessDeniedHandler implements AccessDeniedHandler {
    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException {
        //필요한 권한이 없이 접근하려 할때 403
        ApiResultAttributes.record(request, ErrorStatus._FORBIDDEN.getCode(), false, ErrorStatus._FORBIDDEN.getMessage());
        response.sendError(HttpServletResponse.SC_FORBIDDEN);
    }
}
