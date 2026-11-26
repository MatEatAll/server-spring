package com.eatall.backend.config.logging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * API_ACCESS 로그에 남길 요청·응답 본문과 쿼리 문자열을 만든다.
 *
 * <ul>
 *   <li>토큰·비밀번호·이메일처럼 민감한 필드는 값을 "***"로 가린다 (JSON은 깊이와 상관없이 필드 이름으로 판단)</li>
 *   <li>JSON은 한 줄로 다시 직렬화하고 {@link #MAX_LENGTH}자에서 자른다</li>
 *   <li>파싱되지 않는 JSON, 파일·이미지 같은 바이너리는 내용 없이 종류와 크기만 남긴다</li>
 * </ul>
 */
public class ApiBodyFormatter {

    static final int MAX_LENGTH = 2000;
    static final String MASK = "***";
    static final String EMPTY = "-";

    // 트리 파싱·한 줄 직렬화만 하므로 앱 설정(들여쓰기 등)의 영향을 받지 않게 별도 인스턴스를 쓴다
    private final ObjectMapper objectMapper = new ObjectMapper();

    public String format(byte[] content, String contentType, String encoding) {
        if (content == null || content.length == 0) {
            return EMPTY;
        }
        String type = contentType == null ? "" : contentType.toLowerCase(Locale.ROOT);
        Charset charset = charset(encoding);

        if (type.contains("json")) {
            // JSON은 UTF-8로 고정 (서블릿 응답의 기본 인코딩 ISO-8859-1로 읽으면 한글이 깨진다)
            return formatJson(content, StandardCharsets.UTF_8, type);
        }
        if (type.startsWith("application/x-www-form-urlencoded")) {
            return truncate(maskQuery(new String(content, charset)));
        }
        if (type.startsWith("text/")) {
            return truncate(oneLine(new String(content, charset)));
        }
        return describe(type, content.length);
    }

    /** "a=1&accessToken=xyz" → "a=1&accessToken=***" */
    public String maskQuery(String query) {
        if (query == null || query.isEmpty()) {
            return EMPTY;
        }
        StringBuilder masked = new StringBuilder();
        for (String pair : query.split("&")) {
            if (!masked.isEmpty()) {
                masked.append('&');
            }
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            masked.append(eq >= 0 && isSensitive(key) ? key + "=" + MASK : pair);
        }
        return oneLine(masked.toString());
    }

    private String formatJson(byte[] content, Charset charset, String type) {
        try {
            JsonNode node = objectMapper.readTree(new String(content, charset));
            if (node == null) {
                return EMPTY;
            }
            mask(node);
            return truncate(objectMapper.writeValueAsString(node));
        } catch (Exception e) {
            // 잘린 본문 등 파싱이 안 되면 가릴 수 없으므로 원문을 남기지 않는다
            return "<unparsed " + describeType(type) + ", " + content.length + " bytes>";
        }
    }

    private void mask(JsonNode node) {
        if (node instanceof ObjectNode object) {
            Iterator<Map.Entry<String, JsonNode>> fields = object.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();
                if (isSensitive(field.getKey()) && !field.getValue().isNull()) {
                    field.setValue(TextNode.valueOf(MASK));
                } else {
                    mask(field.getValue());
                }
            }
        } else if (node instanceof ArrayNode array) {
            array.forEach(this::mask);
        }
    }

    static boolean isSensitive(String key) {
        String k = key.toLowerCase(Locale.ROOT);
        return k.contains("token")
                || k.contains("password")
                || k.contains("secret")
                || k.equals("authorization")
                || k.equals("email")
                || k.equals("sessionid");
    }

    private static String truncate(String value) {
        if (value.length() <= MAX_LENGTH) {
            return value;
        }
        return value.substring(0, MAX_LENGTH) + "...(+" + (value.length() - MAX_LENGTH) + " chars)";
    }

    private static String oneLine(String value) {
        return value.replace("\r", "\\r").replace("\n", "\\n");
    }

    private static String describe(String type, int length) {
        return "<" + describeType(type) + ", " + length + " bytes>";
    }

    private static String describeType(String type) {
        if (type.isEmpty()) {
            return "unknown";
        }
        int semicolon = type.indexOf(';');
        return semicolon < 0 ? type : type.substring(0, semicolon);
    }

    private static Charset charset(String encoding) {
        try {
            return encoding == null ? StandardCharsets.UTF_8 : Charset.forName(encoding);
        } catch (Exception e) {
            return StandardCharsets.UTF_8;
        }
    }
}
