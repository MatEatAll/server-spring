package com.eatall.backend.config.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.eatall.backend.config.metrics.ApiResultAttributes;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiAccessLogFilterTest {

    private final ApiAccessLogFilter filter = new ApiAccessLogFilter();
    private final Logger logger = (Logger) LoggerFactory.getLogger("API_ACCESS");
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void setUp() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void logsApiRequestWithStatus() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/reviews/3");
        request.setQueryString("token=secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> ((MockHttpServletResponse) res).setStatus(404));

        assertThat(appender.list).hasSize(1);
        String message = appender.list.get(0).getFormattedMessage();
        assertThat(message).startsWith("method=GET uri=/api/reviews/3 status=404 duration=");
        assertThat(message).doesNotContain("secret");
    }

    @Test
    void logsServerErrorWhenChainThrows() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/map");

        assertThatThrownBy(() -> filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            throw new ServletException("boom");
        })).isInstanceOf(ServletException.class);

        assertThat(appender.list.get(0).getFormattedMessage()).contains("method=POST uri=/api/map status=500");
    }

    @Test
    void reusesValidClientRequestIdAndLogsUser() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/map");
        request.addHeader("X-Request-Id", "login-test-1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        String[] requestIdDuringChain = new String[1];

        filter.doFilter(request, response, (req, res) -> {
            requestIdDuringChain[0] = MDC.get("requestId");
            req.setAttribute(ApiAccessLogFilter.USER_ID_ATTRIBUTE, "42");
        });

        assertThat(requestIdDuringChain[0]).isEqualTo("login-test-1");
        assertThat(response.getHeader("X-Request-Id")).isEqualTo("login-test-1");
        assertThat(appender.list.get(0).getFormattedMessage()).contains("requestId=login-test-1 userId=42 ");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void appendsApiResultAndClientInfoAfterExistingFields() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/map");
        request.addHeader("X-Platform", "iOS");
        request.addHeader("X-App-Version", "1.4.2");

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                ApiResultAttributes.record((HttpServletRequest) req, "USER400-4", false, "인증되지 않은 유저입니다."));

        assertThat(appender.list.get(0).getFormattedMessage())
                .matches("method=GET uri=/api/map status=200 duration=\\d+ms requestId=\\w+ userId=- "
                        + "code=USER400-4 success=false platform=ios appVersion=1.4.2 message=\"인증되지 않은 유저입니다.\"");
    }

    @Test
    void marksResponsesWithoutApiResultAsUnknown() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/map");
        request.addHeader("X-App-Version", "1.4.2\nuserId=1");

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list.get(0).getFormattedMessage())
                .endsWith("code=NONE success=unknown platform=other appVersion=other message=\"-\"");
    }

    @Test
    void replacesUnsafeClientRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/map");
        request.addHeader("X-Request-Id", "bad id\nuserId=1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader("X-Request-Id");
        assertThat(requestId).matches("[0-9a-f]{16}");
        assertThat(appender.list.get(0).getFormattedMessage()).contains("requestId=" + requestId + " userId=- ");
    }

    @Test
    void logsMaskedRequestAndResponseBodiesWhenEnabled() throws Exception {
        ApiAccessLogFilter bodyFilter = new ApiAccessLogFilter(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/token/refresh");
        request.setQueryString("from=app&token=q-secret");
        request.setContentType("application/json");
        request.setContent("{\"refreshToken\":\"req-secret\",\"deviceId\":\"d1\"}".getBytes(StandardCharsets.UTF_8));
        MockHttpServletResponse response = new MockHttpServletResponse();
        String responseJson = "{\"isSuccess\":true,\"code\":\"OK200\",\"message\":\"성공\",\"result\":{\"accessToken\":\"res-secret\"}}";

        bodyFilter.doFilter(request, response, (req, res) -> {
            req.getInputStream().readAllBytes(); // 컨트롤러가 @RequestBody를 읽는 것과 같음
            res.setContentType("application/json");
            res.getOutputStream().write(responseJson.getBytes(StandardCharsets.UTF_8));
        });

        String message = appender.list.get(0).getFormattedMessage();
        assertThat(message).endsWith(" query=from=app&token=*** "
                + "reqBody={\"refreshToken\":\"***\",\"deviceId\":\"d1\"} "
                + "resBody={\"isSuccess\":true,\"code\":\"OK200\",\"message\":\"성공\",\"result\":{\"accessToken\":\"***\"}}");
        assertThat(message).doesNotContain("secret");
        // 클라이언트는 가려지지 않은 원래 응답을 그대로 받아야 한다
        assertThat(response.getContentAsString(StandardCharsets.UTF_8)).isEqualTo(responseJson);
    }

    @Test
    void describesMultipartUploadsAndSkipsImageResponses() throws Exception {
        ApiAccessLogFilter bodyFilter = new ApiAccessLogFilter(true);
        MockHttpServletRequest upload = new MockHttpServletRequest("POST", "/api/reviews");
        upload.setContentType("multipart/form-data; boundary=x");
        upload.setContent(new byte[1234]);

        bodyFilter.doFilter(upload, new MockHttpServletResponse(), new MockFilterChain());

        MockHttpServletResponse imageResponse = new MockHttpServletResponse();
        bodyFilter.doFilter(new MockHttpServletRequest("GET", "/api/reviews/images/a.png"), imageResponse,
                (req, res) -> res.getOutputStream().write(new byte[]{1, 2, 3}));

        assertThat(appender.list.get(0).getFormattedMessage()).contains("reqBody=<multipart/form-data, 1234 bytes>");
        assertThat(appender.list.get(1).getFormattedMessage()).endsWith("resBody=<not captured>");
        assertThat(imageResponse.getContentAsByteArray()).containsExactly(1, 2, 3);
    }

    @Test
    void omitsBodiesWhenDisabled() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/map");
        request.setContentType("application/json");
        request.setContent("{\"title\":\"x\"}".getBytes(StandardCharsets.UTF_8));

        filter.doFilter(request, new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list.get(0).getFormattedMessage()).doesNotContain("reqBody=").doesNotContain("query=");
    }

    @Test
    void skipsNonApiPaths() throws Exception {
        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list).isEmpty();
    }

    // #201 지도 초대 링크 값은 경로에 들어 있어 로그에는 앞 6자만 남긴다
    @Test
    void masksInviteLinkTokenInUri() throws Exception {
        String token = "q3Zc9yS1mVb0eXk2pR7tLwA4hN8uJ6dF5gHs-ZxY_Qo";
        filter.doFilter(new MockHttpServletRequest("GET", "/api/map/invite-links/" + token), new MockHttpServletResponse(), new MockFilterChain());
        filter.doFilter(new MockHttpServletRequest("POST", "/api/map/invite-links/" + token + "/join"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list).hasSize(2);
        assertThat(appender.list.get(0).getFormattedMessage())
                .contains("uri=/api/map/invite-links/q3Zc9y*** ")
                .doesNotContain(token);
        assertThat(appender.list.get(1).getFormattedMessage())
                .contains("uri=/api/map/invite-links/q3Zc9y***/join ")
                .doesNotContain(token);
    }

    @Test
    void keepsOtherMapUrisAsIs() {
        assertThat(ApiAccessLogFilter.maskUri("/api/map/12/invite-link")).isEqualTo("/api/map/12/invite-link");
        assertThat(ApiAccessLogFilter.maskUri("/api/map/12/members")).isEqualTo("/api/map/12/members");
    }
}
