package com.eatall.backend.apiPayload.code.status;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.code.ErrorReasonDTO;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum ErrorStatus implements BaseErrorCode {
    //일반적인 실패 응답
    _INTERNAL_SERVER_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "COMMON500", "서버 에러, 관리자에게 문의 바랍니다."),
    _BAD_REQUEST(HttpStatus.BAD_REQUEST,"COMMON400","잘못된 요청입니다."),
    _UNAUTHORIZED(HttpStatus.UNAUTHORIZED,"COMMON401","인증이 필요합니다."),
    _FORBIDDEN(HttpStatus.FORBIDDEN, "COMMON403", "금지된 요청입니다."),

    //입력값 검증 관련
    VALIDATION_NOT_NULL(HttpStatus.BAD_REQUEST, "VALIDATION400-1", "필수 입력값이 누락되었습니다."),
    VALIDATION_NOT_BLANK(HttpStatus.BAD_REQUEST, "VALIDATION400-2", "공백이 아닌 값을 입력해야 합니다."),
    VALIDATION_NOT_EMPTY(HttpStatus.BAD_REQUEST, "VALIDATION400-3", "비어 있지 않은 값을 입력해야 합니다."),
    VALIDATION_SIZE(HttpStatus.BAD_REQUEST, "VALIDATION400-4", "입력값 길이가 올바르지 않습니다."),
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "VALIDATION400-5", "입력값 검증에 실패했습니다."),

    //Redis
    REDIS_KEY_NOT_FOUND(HttpStatus.NOT_FOUND,"REDIS400-1","Redis에서 해당 키를 찾을 수 없습니다."),
    REDIS_KEY_NOT_MATCH(HttpStatus.INTERNAL_SERVER_ERROR, "REDIS400-2","요청한 Refresh Token이 Redis에 저장된 토큰과 일치하지 않습니다."),

    //암호화 관련
    AES_DECRYPTION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR,"CRYPTO400-1","AES 키 복호화 실패"),
    SOCIAL_TOKEN_DECRYPTION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "CRYPTO400-2","Social Access Token 복호화 실패"),
    RSA_KEYPAIR_GENERATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR,"CRYPTO400-3","RSA 키쌍 생성 중 오류가 발생했습니다."),
    RSA_PRIVATE_KEY_GENERATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR,"CRYPTO400-4","RSA 개인키 생성 중 오류가 발생했습니다."),

//    RSA_PRIVATE_KEY_PARSE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "CRYPTO400_4", "RSA 개인키 파싱에 실패했습니다.")

    //소셜 관련 - 카카오
    KAKAO_RESPONSE_PARSE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "SOCIAL400-1", "카카오 응답 파싱에 실패했습니다."),
    KAKAO_API_CALL_FAILED(HttpStatus.BAD_GATEWAY,"SOCIAL400-2 ","카카오 API 호출에 실패했습니다."),

    //소셜 관련 - 네이버
    NAVER_USER_INFO_FAILED(HttpStatus.BAD_REQUEST, "NAVER401-1", "네이버 사용자 정보 조회에 실패했습니다."),
    NAVER_API_CALL_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "NAVER500-1", "네이버 API 호출에 실패했습니다."),
    NAVER_RESPONSE_PARSE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "NAVER500-2", "네이버 API 응답 파싱에 실패했습니다."),

    //소셜 관련 - 공통
    UNSUPPORTED_SOCIAL_TYPE(HttpStatus.BAD_REQUEST, "SOCIAL401-1", "지원하지 않는 소셜 로그인 타입입니다."),

    //토큰 관련
    REFRESH_TOKEN_EXPIRED(HttpStatus.BAD_REQUEST,"TOKEN400-1", "Refresh Token이 만료되었습니다."),
    REFRESH_TOKEN_NOT_EXISTS(HttpStatus.NO_CONTENT, "TOKEN400-2", "저장된 Refresh Token이 없습니다."),
    REFRESH_TOKEN_NOT_MATCH(HttpStatus.BAD_REQUEST, "TOKEN400-3", "요청한 Refresh Token이 저장된 Refresh Token과 일치하지 않습니다."),
    ALREADY_LOGGED_OUT(HttpStatus.UNAUTHORIZED, "TOKEN401-1", "이미 로그아웃된 토큰입니다."),
    TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "TOKEN401-2", "토큰이 만료되었습니다."),
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "TOKEN401-3", "유효하지 않은 토큰입니다."),

    //유저 관련
    USER_NOT_EXISTS(HttpStatus.NOT_FOUND, "USER400-1", "해당하는 유저를 찾을 수 없습니다."),
    NICKNAME_ALREADY_EXISTS(HttpStatus.CONFLICT,"USER400-2","이미 존재하는 유저 닉네임입니다."),
    INVALID_SEARCH_KEYWORD(HttpStatus.BAD_REQUEST, "USER400-3", "검색어가 null이거나 비어있습니다."),
    USER_NOT_AUTHORIZED(HttpStatus.NOT_ACCEPTABLE, "USER400-4", "인증되지 않은 유저입니다."),
    INVALID_PROFILE_IMAGE_REQUEST(HttpStatus.BAD_REQUEST, "USER400-5", "프로필 이미지는 커스텀 이미지 또는 실제 이미지 중 하나만 선택해야 합니다."),
    // 탈퇴 contents 값 오류 (#227). 되돌릴 수 없는 삭제라 모르는 값은 KEEP으로 처리하지 않고 탈퇴하지 않는다. 실제 HTTP 상태는 200
    INVALID_WITHDRAW_CONTENTS(HttpStatus.BAD_REQUEST, "USER400-6", "탈퇴 선택 값이 올바르지 않습니다. (KEEP, DELETE)"),
    USER_NOT_REGISTERED(HttpStatus.NOT_FOUND, "USER404-1", "가입되지 않은 회원입니다. 닉네임을 입력해 주세요."),

    // 약관 동의 관련 (#204)
    TERMS_TYPE_INVALID(HttpStatus.BAD_REQUEST, "TERMS400-1", "약관 종류가 올바르지 않습니다."),

    // 사용자 차단 관련 (#204). HTTP 상태는 다른 오류처럼 실제로는 200으로 나간다
    BLOCK_SELF(HttpStatus.BAD_REQUEST, "BLOCK400-1", "자기 자신은 차단할 수 없습니다."),

    // 신고 관련 (#204). HTTP 상태는 다른 오류처럼 실제로는 200으로 나간다.
    // 중복 신고는 오류가 아니라 성공(alreadyReported true, PL 결정 D1)이라 REPORT400-3은 쓰지 않는다
    REPORT_INVALID_VALUE(HttpStatus.BAD_REQUEST, "REPORT400-1", "신고 종류나 이유가 올바르지 않습니다."),
    REPORT_SELF(HttpStatus.BAD_REQUEST, "REPORT400-2", "자신의 글이나 계정은 신고할 수 없습니다."),
    REPORT_TARGET_NOT_FOUND(HttpStatus.NOT_FOUND, "REPORT404-1", "신고할 대상을 찾을 수 없습니다."),
    REPORT_ADMIN_ONLY(HttpStatus.FORBIDDEN, "REPORT403-1", "관리자만 신고를 조회·처리할 수 있습니다."),
    REPORT_NOT_FOUND(HttpStatus.NOT_FOUND, "REPORT404-2", "해당하는 신고를 찾을 수 없습니다."),
    REPORT_ALREADY_PROCESSED(HttpStatus.BAD_REQUEST, "REPORT400-4", "이미 처리된 신고입니다."),
    REPORT_ACTION_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "REPORT400-5", "이 신고 대상에는 쓸 수 없는 조치입니다."),

    // 마커 관련 에러
    MAP_NOT_FOUND(HttpStatus.NOT_FOUND, "MAP404-1", "지도를 찾을 수 없습니다."),
    MARKER_NOT_FOUND(HttpStatus.NOT_FOUND, "MARKER404-1", "마커를 찾을 수 없습니다."),
    MARKER_DUPLICATE(HttpStatus.CONFLICT, "MARKER400-2", "이미 등록된 마커입니다."),
    MARKER_PERMISSION_DENIED(HttpStatus.FORBIDDEN, "MARKER403-1", "마커 생성 권한이 없습니다."),
    MARKER_CREATE_FORBIDDEN(HttpStatus.FORBIDDEN, "MARKER403-2", "일반 사용자만 마커를 생성할 수 있습니다."),
    MARKER_DELETE_PERMISSION_DENIED(HttpStatus.FORBIDDEN, "MARKER403-2", "마커를 찾을 수 없거나 삭제 권한이 없습니다."),
    MARKER_ALREADY_DELETED(HttpStatus.BAD_REQUEST, "MARKER400-1", "이미 삭제된 마커입니다."),
    MARKER_NOT_DELETED(HttpStatus.BAD_REQUEST, "MARKER400-2", "삭제되지 않은 마커입니다."),
    MARKER_RESTORE_PERMISSION_DENIED(HttpStatus.FORBIDDEN, "MARKER400-3", "마커 복구 권한이 없습니다."),
    MARKER_RESTORE_PERIOD_EXPIRED(HttpStatus.BAD_REQUEST, "MARKER400-4", "마커 복구 가능 기간이 만료되었습니다."),
    MARKER_RESTORE_DUPLICATE_ADDRESS(HttpStatus.CONFLICT, "MARKER400-5", "복구하려는 주소에 이미 활성 마커가 존재합니다."),
    MAP_PARTICIPATION_NOT_FOUND(HttpStatus.FORBIDDEN, "MAP403-1", "해당 지도에 참여하지 않았습니다."),
    MAP_ACCESS_DENIED(HttpStatus.FORBIDDEN, "MAP403-2", "해당 지도에 접근 권한이 없습니다."),

    //서비스 접근 권한 관련
    AUTHORITY_NOT_EXISTS(HttpStatus.NOT_FOUND, "AUTHORITY400-1", "해당하는 서비스 접근 권한을 찾을 수 없습니다."),

    //지도 관련
    MAP_NOT_EXISTS(HttpStatus.NOT_FOUND, "MAP400-1", "해당하는 지도를 찾을 수 없습니다."),
    MAP_FORBIDDEN_AUTHORITY(HttpStatus.FORBIDDEN, "MAP400-2", "지도 수정 권한이 없습니다."),
    MAP_NOT_OWNER(HttpStatus.FORBIDDEN, "MAP400-3", "지도의 관리자가 아닙니다."),

    //지도 참여 관련
    MAP_PARTICIPANT_NOT_EXISTS(HttpStatus.NOT_FOUND, "MAP_PARTICIPANT400-1", "해당 지도에 참여하고 있지 않습니다."),
    MAP_PARTICIPATION_ALREADY_EXISTS(HttpStatus.CONFLICT, "MAP_PARTICIPANT400-2", "이미 참여 중인 사용자입니다."),
    CANT_REMOVE_SELF(HttpStatus.BAD_REQUEST, "MAP_PARTICIPATION400-3", "자기 자신은 강퇴할 수 없습니다."),

    //지도 초대 관련
    MAP_INVITATION_NOT_EXISTS(HttpStatus.NOT_FOUND, "MAP_INVITATION400-1", "해당 지도에 초대받은 내역이 없습니다."),
    MAP_INVITATION_ALREADY_PROCESSED(HttpStatus.INTERNAL_SERVER_ERROR, "MAP_INVITATION400-2", "이미 처리된 지도 초대입니다."),
    MAP_INVITATION_ALREADY_EXISTS(HttpStatus.CONFLICT, "MAP_INVITATION400-3", "해당 지도에 이미 초대되었습니다."),
    CANT_INVITE_SELF(HttpStatus.INTERNAL_SERVER_ERROR, "MAP_INVITATION400-4", "자기 자신은 초대할 수 없습니다."),
    // 거절된 참여 요청을 거절 뒤 24시간 안에 다시 보냄 (#198). HTTP 상태는 다른 오류처럼 실제로는 200으로 나간다
    MAP_JOIN_REQUEST_RETRY_TOO_SOON(HttpStatus.TOO_MANY_REQUESTS, "MAP_INVITATION400-5", "거절된 참여 요청은 하루가 지난 뒤 다시 보낼 수 있습니다."),
    // 받는 사람이 보내는 사람을 차단함 (#204): 초대받을 사람이 소유자를 차단, 지도 소유자가 요청자를 차단, 수락하는 사람이 상대를 차단.
    // 차단 사실을 직접 말하지 않는 문구. HTTP 상태는 다른 오류처럼 실제로는 200으로 나간다
    MAP_INVITATION_BLOCKED(HttpStatus.FORBIDDEN, "MAP_INVITATION400-6", "초대하거나 참여를 요청할 수 없는 사용자입니다."),
    // 찾기 허용이 꺼진 지도에 참여 요청 (#221). 이미 들어온 요청은 그대로 둔다. HTTP 상태는 실제로는 200으로 나간다
    MAP_JOIN_REQUEST_NOT_DISCOVERABLE(HttpStatus.FORBIDDEN, "MAP_INVITATION400-7", "참여 요청을 받지 않는 지도입니다."),

    //지도 초대 링크 관련 (#201). HTTP 상태는 다른 오류처럼 실제로는 200으로 나간다
    MAP_INVITE_LINK_NOT_EXISTS(HttpStatus.NOT_FOUND, "MAP_INVITE_LINK400-1", "존재하지 않는 초대 링크입니다."),
    MAP_INVITE_LINK_EXPIRED(HttpStatus.GONE, "MAP_INVITE_LINK400-2", "만료된 초대 링크입니다."),
    MAP_INVITE_LINK_DISABLED(HttpStatus.GONE, "MAP_INVITE_LINK400-3", "사용이 중지된 초대 링크입니다."),
    // 강퇴된 사람(#201)과 지도 소유자가 차단한 사람(#204) 모두 이 코드(차단 사실을 따로 드러내지 않음)
    MAP_INVITE_LINK_BANNED(HttpStatus.FORBIDDEN, "MAP_INVITE_LINK400-4", "이 지도에 링크로 참여할 수 없습니다."),

    //관리자 관련
    ADMIN_NOT_EXISTS(HttpStatus.NOT_FOUND, "ADMIN400-1", "해당하는 관리자를 찾을 수 없습니다."),
    ADMIN_INVALID_PASSWORD(HttpStatus.BAD_REQUEST, "ADMIN400-2", "관리자 계정 비밀번호가 일치하지 않습니다."),
  
    //FCM 관련
    FCM_TOKEN_NOT_EXISTS(HttpStatus.NOT_FOUND, "FCM400-1", "해당 유저 소유의 FCM 토큰이 존재하지 않습니다."),
    FCM_SEND_FAILED(HttpStatus.BAD_GATEWAY, "FCM400-2", "FCM 서버로 메시지 전송에 실패했습니다."),

    //파일(이미지) 관련
    UPLOAD_FOLDER_CREATE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "FILE400-1", "업로드 폴더 생성에 실패했습니다."),
    FILE_SAVE_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "FILE400-2", "파일 저장에 실패했습니다."),
    EMPTY_FILE(HttpStatus.BAD_REQUEST, "FILE400-3", "빈 파일은 업로드할 수 없습니다."),
    TOO_BIG_FILE(HttpStatus.PAYLOAD_TOO_LARGE, "FILE400-4", "파일 크기가 너무 큽니다. 최대 10MB까지 업로드 가능합니다."),
    INVALID_FILE_EXTENSION(HttpStatus.BAD_REQUEST, "FILE400-5", "지원하지 않는 파일 형식입니다. jpg, jpeg, png, gif, webp 파일만 업로드 가능합니다."),
    INVALID_FILE_NAME(HttpStatus.BAD_REQUEST, "FILE400-6", "유효하지 않은 파일명입니다."),
    FILE_NOT_FOUND(HttpStatus.NOT_FOUND, "FILE400-7", "요청한 파일을 찾을 수 없습니다."),
    FILE_ACCESS_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "FILE400-8", "파일 접근 중 오류가 발생했습니다."),
    // multipart 한도(application.yaml spring.servlet.multipart.*)를 넘은 요청 (#186). HTTP 413으로 보낸다.
    UPLOAD_SIZE_EXCEEDED(HttpStatus.PAYLOAD_TOO_LARGE, "FILE400-9", "업로드 크기가 너무 큽니다. 사진은 한 장에 최대 10MB, 한 번에 합계 최대 110MB까지 보낼 수 있습니다."),

    //리뷰 관련
    REVIEW_NOT_FOUND(HttpStatus.NOT_FOUND, "REVIEW400-1", "해당하는 리뷰를 찾을 수 없습니다."),
    REVIEW_IMAGE_LIMIT_EXCEEDED(HttpStatus.BAD_REQUEST, "REVIEW400-2", "리뷰 사진은 최대 10장까지 등록할 수 있습니다."),
    REVIEW_CREATE_FORBIDDEN(HttpStatus.FORBIDDEN, "REVIEW403-1", "일반 사용자만 리뷰를 생성할 수 있습니다."),
    // 리뷰 선택형 답(answers, #229). 하나라도 걸리면 리뷰 전체를 저장·수정하지 않는다
    REVIEW_ANSWER_QUESTION_INVALID(HttpStatus.BAD_REQUEST, "REVIEW400-3", "알 수 없는 평가 질문입니다."),
    REVIEW_ANSWER_VALUE_INVALID(HttpStatus.BAD_REQUEST, "REVIEW400-4", "평가 질문에 맞지 않는 답입니다."),
    REVIEW_ANSWER_DUPLICATED(HttpStatus.BAD_REQUEST, "REVIEW400-5", "같은 평가 질문에 답이 두 번 들어 있습니다."),
    // 글·답(EAT_WAY·SEAT 제외)·사진이 모두 없는 리뷰(#229). 구버전 앱이 수정에서 받던 코드(VALIDATION400-2)를 그대로 쓴다
    REVIEW_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST, "VALIDATION400-2", "리뷰 내용을 쓰거나 평가나 사진을 하나 이상 넣어 주세요."),

    //채팅 관련
    CHAT_ROOM_NOT_FOUND(HttpStatus.NOT_FOUND, "CHAT404-1", "채팅방을 찾을 수 없습니다."),
    CHAT_ACCESS_DENIED(HttpStatus.FORBIDDEN, "CHAT403-1", "채팅방 참여자가 아닙니다."),
    CHAT_USER_NOT_FOUND(HttpStatus.NOT_FOUND, "CHAT404-2", "채팅 사용자를 찾을 수 없습니다."),
    CHAT_MESSAGE_EMPTY(HttpStatus.BAD_REQUEST, "CHAT400-1", "메시지 내용은 비어 있을 수 없습니다."),
    CHAT_ROOM_CLOSED(HttpStatus.BAD_REQUEST, "CHAT400-2", "종료된 채팅방에는 메시지를 보낼 수 없습니다."),

    //공지사항 관련 (#199)
    NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "NOTICE404-1", "해당하는 공지사항을 찾을 수 없습니다."),
    NOTICE_ADMIN_ONLY(HttpStatus.FORBIDDEN, "NOTICE403-1", "관리자만 공지사항을 작성·수정·삭제할 수 있습니다."),
    // #214 공지 종류·변화 목록·그림
    NOTICE_IMAGE_URL_INVALID(HttpStatus.BAD_REQUEST, "NOTICE400-1", "공지 그림 주소가 올바르지 않습니다. 그림을 다시 올려 주세요."),
    NOTICE_CHANGES_REQUIRED(HttpStatus.BAD_REQUEST, "NOTICE400-2", "업데이트 공지에는 변화를 1개 이상 넣어 주세요."),
    NOTICE_CHANGES_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "NOTICE400-3", "일반 공지에는 변화 목록을 넣을 수 없습니다."),
    // 일반 공지의 빈 제목·빈 본문: #199 때 @NotBlank가 주던 코드·문구를 그대로 준다(같은 코드 두 뜻 선례: MARKER400-2)
    NOTICE_TITLE_REQUIRED(HttpStatus.BAD_REQUEST, "VALIDATION400-2", "공지 제목을 입력해 주세요."),
    NOTICE_CONTENT_REQUIRED(HttpStatus.BAD_REQUEST, "VALIDATION400-2", "공지 본문을 입력해 주세요."),

    //WebSocket 관련
    WEBSOCKET_UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "WEBSOCKET401-1", "유효한 WebSocket 인증 토큰이 없습니다."),
    WEBSOCKET_AUTHENTICATION_REQUIRED(HttpStatus.UNAUTHORIZED, "WEBSOCKET401-2", "WebSocket 인증 정보가 없습니다."),
    WEBSOCKET_INVALID_DESTINATION(HttpStatus.BAD_REQUEST, "WEBSOCKET400-1", "올바르지 않은 WebSocket 구독 경로입니다.")
    ;

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;

    @Override
    public ErrorReasonDTO getReason() {
        return ErrorReasonDTO.builder()
                .message(message)
                .code(code)
                .isSuccess(false)
                .build();
    }

    @Override
    public ErrorReasonDTO getReasonHttpStatus() {
        return ErrorReasonDTO.builder()
                .message(message)
                .code(code)
                .isSuccess(false)
                .httpStatus(httpStatus)
                .build()
                ;
    }
}
