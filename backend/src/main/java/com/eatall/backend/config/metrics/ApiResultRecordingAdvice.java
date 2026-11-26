package com.eatall.backend.config.metrics;

import com.eatall.backend.apiPayload.ApiResponse;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 컨트롤러와 GlobalException이 돌려주는 ApiResponse의 code·isSuccess를 요청 속성에 남긴다.
 * 응답 본문은 바꾸지 않는다.
 */
@RestControllerAdvice
public class ApiResultRecordingAdvice implements ResponseBodyAdvice<Object> {

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returnType, MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request, ServerHttpResponse response) {
        if (body instanceof ApiResponse<?> apiResponse && request instanceof ServletServerHttpRequest servletRequest) {
            ApiResultAttributes.record(servletRequest.getServletRequest(),
                    apiResponse.getCode(), apiResponse.getIsSuccess(), apiResponse.getMessage());
        }
        return body;
    }
}
