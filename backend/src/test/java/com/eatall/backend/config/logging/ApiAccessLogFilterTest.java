package com.eatall.backend.config.logging;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
    void skipsNonApiPaths() throws Exception {
        filter.doFilter(new MockHttpServletRequest("GET", "/actuator/health"), new MockHttpServletResponse(), new MockFilterChain());

        assertThat(appender.list).isEmpty();
    }
}
