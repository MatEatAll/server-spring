package com.eatall.backend.apiPayload.exception;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.*;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalException {
    @ExceptionHandler(CryptoExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleCryptoException(CryptoExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(RedisExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleRedisException(RedisExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(SocialExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleSocialException(SocialExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(TokenExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleTokenException(TokenExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(UserExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleUserException(UserExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(AuthorityExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleAuthorityException(AuthorityExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(MapExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleMapException(MapExceptionHandler handler){
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(FcmExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleFcmException(FcmExceptionHandler handler){
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(MapInvitationExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleMapInvitationException(MapInvitationExceptionHandler handler){
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(MapParticipationExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleMapParticipationException(MapParticipationExceptionHandler handler){
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }
}
