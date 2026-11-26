package com.eatall.backend.config.logging;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ApiBodyFormatterTest {

    private final ApiBodyFormatter formatter = new ApiBodyFormatter();

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void masksSensitiveJsonFieldsAtAnyDepthAndKeepsOneLine() {
        String body = """
                {
                  "isSuccess": true,
                  "result": {
                    "accessToken": "eyJhbGci.secret",
                    "refreshToken": "r-secret",
                    "user": { "email": "a@b.com", "nickname": "맛집러" },
                    "items": [ { "fcmToken": "f-secret", "id": 1 } ],
                    "password": null
                  }
                }
                """;

        String formatted = formatter.format(utf8(body), "application/json", "ISO-8859-1");

        assertThat(formatted).isEqualTo("{\"isSuccess\":true,\"result\":{\"accessToken\":\"***\",\"refreshToken\":\"***\","
                + "\"user\":{\"email\":\"***\",\"nickname\":\"맛집러\"},\"items\":[{\"fcmToken\":\"***\",\"id\":1}],\"password\":null}}");
    }

    @Test
    void doesNotLeakUnparsableJson() {
        String formatted = formatter.format(utf8("{\"accessToken\":\"abc"), "application/json;charset=UTF-8", null);

        assertThat(formatted).isEqualTo("<unparsed application/json, 19 bytes>");
    }

    @Test
    void truncatesLongBodies() {
        String formatted = formatter.format(utf8("{\"v\":\"" + "a".repeat(3000) + "\"}"), "application/json", null);

        assertThat(formatted).hasSize(ApiBodyFormatter.MAX_LENGTH + "...(+1008 chars)".length());
        assertThat(formatted).endsWith("...(+1008 chars)");
    }

    @Test
    void describesBinaryAndEmptyBodies() {
        assertThat(formatter.format(new byte[]{1, 2, 3}, "image/png", null)).isEqualTo("<image/png, 3 bytes>");
        assertThat(formatter.format(new byte[0], "application/json", null)).isEqualTo("-");
        assertThat(formatter.format(null, null, null)).isEqualTo("-");
    }

    @Test
    void keepsPlainTextOnOneLine() {
        assertThat(formatter.format(utf8("hello\nworld"), "text/plain;charset=UTF-8", "UTF-8")).isEqualTo("hello\\nworld");
    }

    @Test
    void masksSensitiveQueryParameters() {
        assertThat(formatter.maskQuery("name=test&token=abc&page=1")).isEqualTo("name=test&token=***&page=1");
        assertThat(formatter.maskQuery(null)).isEqualTo("-");
    }
}
