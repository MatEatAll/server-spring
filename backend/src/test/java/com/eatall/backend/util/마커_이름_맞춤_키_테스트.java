package com.eatall.backend.util;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * #196 마커 중복 판정용 이름 맞춤: HTML 문자 한 번 풀기 → 띄어쓰기 모두 빼기 → 소문자(Locale.ROOT).
 */
@DisplayName("마커 이름 맞춤 키 (#196)")
class 마커_이름_맞춤_키_테스트 {

    @ParameterizedTest(name = "\"{0}\" = \"{1}\"")
    @CsvSource(delimiter = '|', quoteCharacter = '"', ignoreLeadingAndTrailingWhitespace = false, value = {
            "스타 벅스|스타벅스",
            " 스타벅스 |스타벅스",
            "Cafe ABC|cafe abc",
            "CAFE ABC|cafeabc",
            "피자&amp;파스타|피자&파스타",
            "피자 &amp; 파스타|피자&파스타",
            "&#39;서면&apos;본점|'서면'본점",
            "버거&nbsp;킹|버거킹",
    })
    @DisplayName("띄어쓰기·대소문자·HTML 문자만 다르면 같은 이름")
    void 같은_이름(String a, String b) {
        assertTrue(MarkerNameMatcher.sameName(a, b));
    }

    @Test
    @DisplayName("탭·줄바꿈·NBSP(U+00A0)·전각 공백(U+3000)·U+202F도 띄어쓰기로 뺀다")
    void 여러_띄어쓰기() {
        assertEquals("스타벅스롯데점", MarkerNameMatcher.toMatchKey("스타\t벅스\n롯데 점"));
        assertEquals("스타벅스롯데점", MarkerNameMatcher.toMatchKey("　스타벅스 롯데점　"));
    }

    @Test
    @DisplayName("다른 이름은 다르다")
    void 다른_이름() {
        assertFalse(MarkerNameMatcher.sameName("스타벅스 롯데백화점점", "투썸플레이스 롯데백화점점"));
        assertFalse(MarkerNameMatcher.sameName("피자&파스타", "피자파스타"));
    }

    @Test
    @DisplayName("HTML 문자는 한 번만 푼다: &amp;amp;는 &amp;까지만")
    void 한_번만_풀기() {
        assertEquals("a&amp;b", MarkerNameMatcher.toMatchKey("A&amp;amp;B"));
        assertFalse(MarkerNameMatcher.sameName("A&amp;amp;B", "A&B"));
    }

    @Test
    @DisplayName("제로폭 공백(U+200B)은 띄어쓰기가 아니라 남긴다")
    void 제로폭_공백_유지() {
        assertEquals("스타​벅스", MarkerNameMatcher.toMatchKey("스타​벅스"));
        assertFalse(MarkerNameMatcher.sameName("스타​벅스", "스타벅스"));
    }

    @Test
    @DisplayName("null은 빈 문자열, 저장값 문자열 자체는 바꾸지 않는다")
    void null_처리() {
        assertEquals("", MarkerNameMatcher.toMatchKey(null));
        String original = "Cafe &amp; Bar";
        MarkerNameMatcher.toMatchKey(original);
        assertEquals("Cafe &amp; Bar", original);
    }

    @Test
    @DisplayName("기본 로캘이 터키어여도 소문자 변환 결과가 같다(Locale.ROOT)")
    void 로캘_무관() {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertEquals("pizzai", MarkerNameMatcher.toMatchKey("PIZZA I"));
        } finally {
            Locale.setDefault(previous);
        }
    }
}
