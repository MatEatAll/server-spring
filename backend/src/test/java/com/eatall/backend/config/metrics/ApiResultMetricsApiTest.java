package com.eatall.backend.config.metrics;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.actuate.observability.AutoConfigureObservability;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760",
        // 본문 로깅(응답 버퍼링)을 켠 상태에서도 응답 본문·메트릭이 그대로인지 함께 확인
        "api-log.body.enabled=true"
})
@AutoConfigureMockMvc
@AutoConfigureObservability(tracing = false)
@DisplayName("http.server.requests 메트릭에 응답 code·클라이언트 정보 태그가 붙는다")
class ApiResultMetricsApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private MeterRegistry meterRegistry;

    @Test
    @DisplayName("HTTP 200으로 나간 비즈니스 실패도 api_success=false로 남는다")
    void businessFailureWithHttp200() throws Exception {
        // #132 이후 토큰 없는 GET /api/map(USER400-4)은 HTTP 401이므로,
        // HTTP 200 비즈니스 실패 예로 잘못된 refresh token 재발급(TOKEN400-1)을 쓴다
        mockMvc.perform(post("/api/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"abc.def.ghi\"}")
                        .header("X-Platform", "Android")
                        .header("X-App-Version", "2.0.1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("TOKEN400-1"));

        Timer timer = meterRegistry.find("http.server.requests")
                .tag("uri", "/api/token/refresh")
                .tag("status", "200")
                .tag("api_code", "TOKEN400-1")
                .tag("api_success", "false")
                .tag("platform", "android")
                .tag("app_version", "2.0.1")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("SuccessStatus·ErrorStatus 전체가 api_code_info로 나가고, code의 앞뒤 공백은 지워진다")
    void exportsCodeCatalog() {
        int enumCount = SuccessStatus.values().length + ErrorStatus.values().length;
        assertThat(meterRegistry.find("api.code.info").gauges()).hasSize(enumCount);

        Gauge unauthorized = meterRegistry.find("api.code.info").tag("name", "_UNAUTHORIZED").gauge();
        assertThat(unauthorized).isNotNull();
        assertThat(unauthorized.getId().getTag("api_code")).isEqualTo("COMMON401");
        assertThat(unauthorized.getId().getTag("http_status")).isEqualTo("401");
        assertThat(unauthorized.getId().getTag("message")).isEqualTo("인증이 필요합니다.");
        assertThat(unauthorized.getId().getTag("type")).isEqualTo("error");

        // Enum에는 "SOCIAL400-2 "로 공백이 붙어 있다
        assertThat(meterRegistry.find("api.code.info").tag("name", "KAKAO_API_CALL_FAILED").gauge().getId().getTag("api_code"))
                .isEqualTo("SOCIAL400-2");
    }

    @Test
    @DisplayName("시큐리티 EntryPoint가 직접 쓴 401 응답도 code가 남고, 헤더가 없으면 other")
    void securityEntryPointFailure() throws Exception {
        mockMvc.perform(get("/api/user/search").param("name", "test"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        Timer timer = meterRegistry.find("http.server.requests")
                .tag("status", "401")
                .tag("api_code", "COMMON401")
                .tag("api_success", "false")
                .tag("platform", "other")
                .tag("app_version", "other")
                .timer();
        assertThat(timer).isNotNull();
        assertThat(timer.count()).isGreaterThanOrEqualTo(1);
    }
}
