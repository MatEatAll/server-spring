package com.eatall.backend.config.jwt;


import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.config.metrics.ApiResultAttributes;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class JwtAuthenticationEntryPoint implements AuthenticationEntryPoint {
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public void commence(HttpServletRequest request,
                         HttpServletResponse response,
                         AuthenticationException authException) throws IOException {
        
        response.setContentType("application/json;charset=UTF-8");
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);

        ErrorStatus errorStatus = (ErrorStatus) request.getAttribute(JwtAuthenticationFilter.TOKEN_ERROR_ATTRIBUTE);
        
        // 필터에서 설정한 특정 예외가 없다면 일반적인 인증 에러 사용
        if (errorStatus == null) {
            errorStatus = ErrorStatus._UNAUTHORIZED;
        }

        ApiResponse<Object> apiResponse = ApiResponse.onFailure(
                errorStatus.getCode(),
                errorStatus.getMessage(),
                null
        );
        ApiResultAttributes.record(request, apiResponse.getCode(), apiResponse.getIsSuccess(), apiResponse.getMessage());

        response.getWriter().write(objectMapper.writeValueAsString(apiResponse));
    }
}
