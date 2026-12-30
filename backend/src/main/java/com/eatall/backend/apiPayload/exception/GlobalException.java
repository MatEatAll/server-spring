package com.eatall.backend.apiPayload.exception;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.*;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

@Slf4j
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
    public ApiResponse<ErrorStatus> handleUserException(UserExceptionHandler handler, HttpServletResponse response) {
        String code = handler.getErrorReason().getCode();
        // 로그인이 필요한 API에 인증 없이 들어온 경우: 본문 code(USER400-4)는 그대로 두고 HTTP 상태만 401 (#132)
        if (ErrorStatus.USER_NOT_AUTHORIZED.getCode().equals(code)) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        }
        return ApiResponse.onFailure(code, handler.getMessage(), null);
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

    // 지도 초대 링크 (#201): MAP_INVITE_LINK400-1~4, 링크 참여 때 이미 멤버면 MAP_PARTICIPANT400-2 + result.mapId.
    // 다른 실패와 달리 result를 담을 수 있다(없으면 null → result 키 생략)
    @ExceptionHandler(MapInviteLinkExceptionHandler.class)
    public ApiResponse<Object> handleMapInviteLinkException(MapInviteLinkExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), handler.getResult());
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

    @ExceptionHandler(AdminExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleAdminException(AdminExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(ChatExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleChatException(ChatExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // 공지사항 (#199): NOTICE404-1, NOTICE403-1
    @ExceptionHandler(NoticeExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleNoticeException(NoticeExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // 신고 (#204): REPORT400-1·2·4·5, REPORT404-1·2, REPORT403-1
    @ExceptionHandler(ReportExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleReportException(ReportExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    @ExceptionHandler(WebSocketExceptionHandler.class)
    public ApiResponse<ErrorStatus> handleWebSocketException(WebSocketExceptionHandler handler) {
        return ApiResponse.onFailure(handler.getErrorReason().getCode(), handler.getMessage(), null);
    }

    // multipart 업로드 크기 한도 초과 (#186): 파일당(max-file-size)·요청 전체(max-request-size) 모두 이 예외로 온다.
    // 처리기가 없으면 Spring 기본 처리로 HTTP 413 + 빈 본문이 나갔다. 상태는 413 그대로 두고 본문을 ApiResponse로 준다.
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ApiResponse<ErrorStatus> handleMaxUploadSizeExceeded(MaxUploadSizeExceededException ex,
                                                                HttpServletResponse response) {
        log.warn("[GlobalException] 업로드 크기 한도 초과: {}", ex.getMessage());
        response.setStatus(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE);
        ErrorStatus status = ErrorStatus.UPLOAD_SIZE_EXCEEDED;
        return ApiResponse.onFailure(status.getCode(), status.getMessage(), null);
    }

    // @Valid 검증 실패
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<ErrorStatus> handleValidationException(MethodArgumentNotValidException ex) {
        FieldError fieldError = ex.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .orElse(null);

        ErrorStatus errorStatus = ErrorStatus.VALIDATION_FAILED;

        if (fieldError != null && fieldError.getCode() != null) {
            errorStatus = switch (fieldError.getCode()) {
                case "NotNull" -> ErrorStatus.VALIDATION_NOT_NULL;
                case "NotBlank" -> ErrorStatus.VALIDATION_NOT_BLANK;
                case "NotEmpty" -> ErrorStatus.VALIDATION_NOT_EMPTY;
                case "Size" -> ErrorStatus.VALIDATION_SIZE;
                default -> ErrorStatus.VALIDATION_FAILED;
            };
        }

        String message = fieldError != null && fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage()
                : errorStatus.getMessage();

        return ApiResponse.onFailure(errorStatus.getCode(), message, null);
    }
}
