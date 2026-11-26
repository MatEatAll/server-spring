package com.eatall.backend.config.metrics;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

class ApiResultAttributesTest {

    @Test
    void defaultsWhenNothingRecorded() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(ApiResultAttributes.code(request)).isEqualTo("NONE");
        assertThat(ApiResultAttributes.success(request)).isEqualTo("unknown");
        assertThat(ApiResultAttributes.platform(request)).isEqualTo("other");
        assertThat(ApiResultAttributes.appVersion(request)).isEqualTo("other");
    }

    @Test
    void readsRecordedResultAndNormalizesHeaders() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Platform", " IOS ");
        request.addHeader("X-App-Version", "1.12.3");
        ApiResultAttributes.record(request, " MAP400-2 ", false, "지도 수정 권한이 없습니다.");

        assertThat(ApiResultAttributes.code(request)).isEqualTo("MAP400-2");
        assertThat(ApiResultAttributes.success(request)).isEqualTo("false");
        assertThat(ApiResultAttributes.platform(request)).isEqualTo("ios");
        assertThat(ApiResultAttributes.appVersion(request)).isEqualTo("1.12.3");
    }

    @Test
    void rejectsUnboundedOrUnsafeValues() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Platform", "windows");
        request.addHeader("X-App-Version", "1.4.2-beta+build.77");
        ApiResultAttributes.record(request, "bad code\nuserId=1", false, "줄\n바꿈 \"따옴표\"");

        assertThat(ApiResultAttributes.code(request)).isEqualTo("other");
        assertThat(ApiResultAttributes.platform(request)).isEqualTo("other");
        assertThat(ApiResultAttributes.appVersion(request)).isEqualTo("other");
        assertThat(ApiResultAttributes.message(request)).isEqualTo("줄 바꿈 '따옴표'");
    }
}
