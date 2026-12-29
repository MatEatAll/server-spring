package com.eatall.backend.util;

import java.util.Locale;

/**
 * 마커 중복 판정용 이름 비교 (#196).
 * 비교할 때만 이름을 맞추고, 저장하는 이름은 바꾸지 않는다.
 * 맞춤 순서: HTML 문자 한 번 풀기(#189 {@link HtmlTextUtil#unescapeOnce}) → 띄어쓰기 모두 빼기 → 소문자.
 */
public final class MarkerNameMatcher {

    private MarkerNameMatcher() {
    }

    /**
     * 비교 키. null이면 빈 문자열.
     * 띄어쓰기는 앞뒤뿐 아니라 가운데도 모두 뺀다: {@link Character#isWhitespace}(공백·탭·줄바꿈·전각 공백 U+3000)와
     * {@link Character#isSpaceChar}(NBSP U+00A0 등). HTML 문자를 먼저 풀어 {@code &nbsp;}도 함께 빠진다.
     * 제로폭 공백(U+200B) 같은 보이지 않는 글자는 띄어쓰기가 아니라 남긴다.
     */
    public static String toMatchKey(String name) {
        if (name == null) return "";
        String unescaped = HtmlTextUtil.unescapeOnce(name);
        StringBuilder sb = new StringBuilder(unescaped.length());
        unescaped.codePoints()
                .filter(cp -> !Character.isWhitespace(cp) && !Character.isSpaceChar(cp))
                .forEach(sb::appendCodePoint);
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    /** 맞춘 이름이 같으면 true. */
    public static boolean sameName(String a, String b) {
        return toMatchKey(a).equals(toMatchKey(b));
    }
}
