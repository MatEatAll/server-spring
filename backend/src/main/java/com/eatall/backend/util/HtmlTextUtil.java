package com.eatall.backend.util;

import org.springframework.web.util.HtmlUtils;

/**
 * 네이버 지역검색 결과처럼 HTML 태그·HTML 문자가 섞인 글자를 다룬다 (#189).
 */
public final class HtmlTextUtil {

    private HtmlTextUtil() {
    }

    /**
     * HTML 태그({@code <b>} 등)를 지운다. HTML 문자를 풀기 전에 해야
     * 원래 글자에 있던 {@code &lt;b&gt;}가 풀린 뒤 태그로 오인돼 지워지지 않는다.
     */
    public static String removeTags(String text) {
        if (text == null) return null;
        return text.replaceAll("<[^>]*>", "");
    }

    /**
     * HTML 문자를 한 번만 푼다. 이름 있는 문자({@code &amp; &lt; &gt; &quot; &apos;})와
     * 숫자 문자({@code &#39; &#x27;})를 모두 다룬다.
     * 이미 풀린 글자({@code 피자&파스타})는 그대로 두고,
     * 두 번 감싼 글자({@code &amp;amp;})는 {@code &amp;}까지만 푼다.
     */
    public static String unescapeOnce(String text) {
        if (text == null || text.indexOf('&') < 0) return text;
        // Spring HtmlUtils(HTML 4 표)는 &apos;를 모른다. 같은 뜻의 숫자 문자로 바꿔 한 번에 푼다.
        // "&amp;apos;" 안에는 "&apos;"가 없으므로 이 치환이 두 번 풀림을 만들지 않는다.
        return HtmlUtils.htmlUnescape(text.replace("&apos;", "&#39;"));
    }
}
