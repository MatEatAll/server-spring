package com.eatall.backend.config.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.ServletException;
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
        assertThat(appender.list.get(0).getFormattedMessage()).endsWith("requestId=login-test-1 userId=42");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    void replacesUnsafeClientRequestId() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/map");
        request.addHeader("X-Request-Id", "bad id\nuserId=1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        String requestId = response.getHeader("X-Request-Id");
        assertThat(requestId).matches("[0-9a-f]{16}");
        assertThat(appender.list.get(0).getFormattedMessage()).endsWith("requestId=" + requestId + " userId=-");
    }

    @Test
    void skipsNonApiPaths() throws Exception {
        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list).isEmpty();
    }
}
