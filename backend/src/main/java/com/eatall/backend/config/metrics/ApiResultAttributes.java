package com.eatall.backend.config.metrics;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 요청 하나의 비즈니스 결과(응답 본문의 code·isSuccess)와 클라이언트 정보(플랫폼·앱 버전)를
 * 요청 속성으로 주고받기 위한 도우미.
 *
 * <p>실패 응답도 HTTP 200으로 나가는 API가 있어 상태 코드만으로는 실패를 알 수 없다.
 * 응답을 만드는 쪽(ResponseBodyAdvice, 시큐리티 핸들러)이 여기에 결과를 남기고,
 * 메트릭(http.server.requests)과 API_ACCESS 로그가 이를 읽어 태그·필드로 남긴다.
 */
public final class ApiResultAttributes {

    public static final String CODE_ATTRIBUTE = ApiResultAttributes.class.getName() + ".code";
    public static final String SUCCESS_ATTRIBUTE = ApiResultAttributes.class.getName() + ".success";
    public static final String MESSAGE_ATTRIBUTE = ApiResultAttributes.class.getName() + ".message";

    public static final String PLATFORM_HEADER = "X-Platform";
    public static final String APP_VERSION_HEADER = "X-App-Version";

    /** ApiResponse를 거치지 않은 응답(정적 파일, 처리되지 않은 예외 등) */
    public static final String NO_CODE = "NONE";
    public static final String UNKNOWN = "unknown";
    public static final String OTHER = "other";

    // 메트릭 라벨·로그에 들어가므로 값의 종류와 문자 집합을 제한한다
    private static final Pattern VALID_CODE = Pattern.compile("[A-Za-z0-9_-]{1,32}");
    private static final Pattern VALID_APP_VERSION = Pattern.compile("\\d{1,3}\\.\\d{1,3}\\.\\d{1,3}");

    private ApiResultAttributes() {
    }

    public static void record(HttpServletRequest request, String code, Boolean success, String message) {
        request.setAttribute(CODE_ATTRIBUTE, code);
        request.setAttribute(SUCCESS_ATTRIBUTE, success);
        request.setAttribute(MESSAGE_ATTRIBUTE, message);
    }

    public static String code(HttpServletRequest request) {
        Object code = request.getAttribute(CODE_ATTRIBUTE);
        return code == null ? NO_CODE : normalizeCode(code.toString());
    }

    /** Enum에 "SOCIAL400-2 "처럼 공백이 섞인 code가 있어 앞뒤 공백은 지운다 */
    public static String normalizeCode(String code) {
        String value = code.trim();
        return VALID_CODE.matcher(value).matches() ? value : OTHER;
    }

    /** 응답 본문의 message. 로그 한 줄을 깨지 않도록 줄바꿈과 큰따옴표를 바꾼다. 없으면 "-" */
    public static String message(HttpServletRequest request) {
        Object message = request.getAttribute(MESSAGE_ATTRIBUTE);
        if (message == null) {
            return "-";
        }
        return message.toString().replaceAll("[\\r\\n]+", " ").replace('"', '\'');
    }

    /** "true" / "false" / "unknown"(ApiResponse가 아닌 응답) */
    public static String success(HttpServletRequest request) {
        Object success = request.getAttribute(SUCCESS_ATTRIBUTE);
        return success == null ? UNKNOWN : success.toString();
    }

    /** "ios" / "android" / "other" */
    public static String platform(HttpServletRequest request) {
        String header = request.getHeader(PLATFORM_HEADER);
        if (header == null) {
            return OTHER;
        }
        String platform = header.trim().toLowerCase(Locale.ROOT);
        return platform.equals("ios") || platform.equals("android") ? platform : OTHER;
    }

    /** "1.4.2" 형식만 그대로 두고 나머지는 "other" */
    public static String appVersion(HttpServletRequest request) {
        String header = request.getHeader(APP_VERSION_HEADER);
        if (header == null) {
            return OTHER;
        }
        String version = header.trim();
        return VALID_APP_VERSION.matcher(version).matches() ? version : OTHER;
    }
}
