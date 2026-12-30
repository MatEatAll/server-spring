package com.eatall.backend.config.logging;

import com.eatall.backend.config.metrics.ApiResultAttributes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingRequestWrapper;
import org.springframework.web.util.ContentCachingResponseWrapper;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

// Runs before Spring Security so rejected requests (401/403) are logged too.
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ApiAccessLogFilter extends OncePerRequestFilter {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";
    public static final String REQUEST_ID_MDC_KEY = "requestId";
    public static final String USER_ID_ATTRIBUTE = ApiAccessLogFilter.class.getName() + ".userId";

    // Client-supplied IDs end up in log lines, so only allow a safe charset.
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("[A-Za-z0-9_-]{1,64}");

    // 요청 본문은 이 크기까지만 메모리에 담는다 (넘으면 잘려서 "<unparsed ...>"로 남음)
    private static final int REQUEST_BODY_CACHE_LIMIT = 64 * 1024;

    // 이미지 조회 응답은 본문을 담지 않고 그대로 흘려보낸다
    private static final Pattern BINARY_RESPONSE_URI = Pattern.compile(".*/(images|profile-images)/.*");

    // 지도 초대 링크 값(#201)은 경로에 들어 있다. 링크를 가진 사람은 누구나 지도 정보를 볼 수 있으므로 로그에는 앞 6자만 남긴다
    private static final Pattern INVITE_LINK_TOKEN_URI = Pattern.compile("^(/api/map/invite-links/)([^/]{1,6})[^/]*");

    private static final Logger log = LoggerFactory.getLogger("API_ACCESS");

    private final boolean bodyLoggingEnabled;
    private final ApiBodyFormatter bodyFormatter = new ApiBodyFormatter();

    public ApiAccessLogFilter() {
        this(false);
    }

    /**
     * @param bodyLoggingEnabled true면 쿼리·요청 본문·응답 본문도 남긴다 (민감 필드는 가림).
     *                           api-log.body.enabled (환경변수 API_LOG_BODY_ENABLED)
     */
    @Autowired
    public ApiAccessLogFilter(@Value("${api-log.body.enabled:false}") boolean bodyLoggingEnabled) {
        this.bodyLoggingEnabled = bodyLoggingEnabled;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String requestId = resolveRequestId(request);
        MDC.put(REQUEST_ID_MDC_KEY, requestId);
        response.setHeader(REQUEST_ID_HEADER, requestId);

        ContentCachingRequestWrapper cachedRequest = null;
        ContentCachingResponseWrapper cachedResponse = null;
        if (bodyLoggingEnabled) {
            cachedRequest = new ContentCachingRequestWrapper(request, REQUEST_BODY_CACHE_LIMIT);
            request = cachedRequest;
            if (!BINARY_RESPONSE_URI.matcher(request.getRequestURI()).matches()) {
                cachedResponse = new ContentCachingResponseWrapper(response);
                response = cachedResponse;
            }
        }

        long start = System.currentTimeMillis();
        boolean failed = false;
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            failed = true;
            throw e;
        } finally {
            try {
                int status = failed ? HttpServletResponse.SC_INTERNAL_SERVER_ERROR : response.getStatus();
                long elapsed = System.currentTimeMillis() - start;
                logAccess(request, status, elapsed, requestId, cachedRequest, cachedResponse);
            } finally {
                if (cachedResponse != null) {
                    // 담아 둔 응답 본문을 실제 응답으로 내보낸다 (빠뜨리면 클라이언트가 빈 본문을 받음)
                    cachedResponse.copyBodyToResponse();
                }
                MDC.remove(REQUEST_ID_MDC_KEY);
            }
        }
    }

    // 대시보드가 앞쪽 필드를 정규식으로 파싱하므로 새 필드는 항상 뒤에 붙이고, 본문(resBody)은 맨 끝에 둔다
    private void logAccess(HttpServletRequest request, int status, long elapsed, String requestId,
                           ContentCachingRequestWrapper cachedRequest, ContentCachingResponseWrapper cachedResponse) {
        Object userId = request.getAttribute(USER_ID_ATTRIBUTE);
        String base = String.format(
                "method=%s uri=%s status=%d duration=%dms requestId=%s userId=%s code=%s success=%s platform=%s appVersion=%s message=\"%s\"",
                request.getMethod(), maskUri(request.getRequestURI()), status, elapsed, requestId, userId == null ? "-" : userId,
                ApiResultAttributes.code(request), ApiResultAttributes.success(request),
                ApiResultAttributes.platform(request), ApiResultAttributes.appVersion(request),
                ApiResultAttributes.message(request));
        if (!bodyLoggingEnabled) {
            log.info(base);
            return;
        }
        log.info("{} query={} reqBody={} resBody={}", base,
                bodyFormatter.maskQuery(request.getQueryString()),
                requestBody(cachedRequest),
                responseBody(cachedResponse));
    }

    static String maskUri(String uri) {
        if (uri == null) {
            return null;
        }
        return INVITE_LINK_TOKEN_URI.matcher(uri).replaceFirst("$1$2***");
    }

    private String requestBody(ContentCachingRequestWrapper request) {
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase(Locale.ROOT).startsWith("multipart/")) {
            // 파일 업로드는 서블릿 컨테이너가 직접 읽어서 캐시에 남지 않으므로 크기만 남긴다
            return "<multipart/form-data, " + request.getContentLengthLong() + " bytes>";
        }
        return bodyFormatter.format(request.getContentAsByteArray(), contentType, request.getCharacterEncoding());
    }

    private String responseBody(ContentCachingResponseWrapper response) {
        if (response == null) {
            return "<not captured>";
        }
        return bodyFormatter.format(response.getContentAsByteArray(), response.getContentType(), response.getCharacterEncoding());
    }

    private String resolveRequestId(HttpServletRequest request) {
        String header = request.getHeader(REQUEST_ID_HEADER);
        if (header != null && VALID_REQUEST_ID.matcher(header).matches()) {
            return header;
        }
        return UUID.randomUUID().toString().replace("-", "").substring(0, 16);
    }
}
