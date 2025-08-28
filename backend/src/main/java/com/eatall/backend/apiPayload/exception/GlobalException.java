package com.eatall.backend.apiPayload.exception;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;
import java.util.stream.Collectors;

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
    public ApiResponse<ErrorStatus> handleMapParticipationException(MapParticipationExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // 마커 관련 예외 처리 추가
    @ExceptionHandler(MarkerExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleMarkerException(MarkerExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // 리뷰 관련 예외 처리 추가
    @ExceptionHandler(ReviewExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleReviewException(ReviewExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // 파일 서비스 관련 예외 처리 추가
    @ExceptionHandler(FileExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleFileException(FileExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // @Valid 검증 실패 처리 추가
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<List<String>> handleValidationException(MethodArgumentNotValidException ex) {
        // 모든 검증 에러 메시지 수집
        List<String> errorMessages = ex.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.toList());

        // 첫 번째 메시지를 대표 메시지로, 전체 리스트를 result에
        String mainMessage = errorMessages.get(0);

        return ApiResponse.onFailure("VALIDATION_FAILED", "입력값 검증에 실패했습니다.", errorMessages);
    }

    @ExceptionHandler(AdminExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleAdminException(AdminExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }
}