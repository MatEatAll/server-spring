package com.eatall.backend.service;

import com.eatall.backend.util.HtmlTextUtil;
import com.eatall.backend.web.dto.restaurantdto.RestaurantSearchResponseDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * #189 네이버 지역검색 결과의 HTML 문자(&amp; 등)를 풀어서 준다.
 */
class 가게_검색_HTML_문자_테스트 {

    private final NaverSearchService naverSearchService = new NaverSearchService(new ObjectMapper());

    private static String naverResponse(String title, String address, String roadAddress) {
        return """
                {"lastBuildDate":"Sun, 27 Dec 2026 22:14:03 +0900","total":1,"start":1,"display":1,
                 "items":[{"title":%s,"link":"","category":"음식점>이탈리아음식","description":"",
                 "telephone":"","address":%s,"roadAddress":%s,"mapx":"1290590000","mapy":"351550000"}]}
                """.formatted(json(title), json(address), json(roadAddress));
    }

    private static String json(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    @DisplayName("검색 결과 이름의 &amp;를 &로 풀고 <b> 태그는 지운다 (#189 재현: EU 피자&amp;파스타 서면본점)")
    @Test
    void 검색_이름_HTML_문자_풀기() throws Exception {
        List<RestaurantSearchResponseDTO> result = naverSearchService.toRestaurantDTOs(naverResponse(
                "EU <b>피자</b>&amp;파스타 서면본점",
                "부산광역시 부산진구 부전동 1-1",
                "부산광역시 부산진구 서면로 1"));

        assertEquals("EU 피자&파스타 서면본점", result.get(0).getTitle());
    }

    @DisplayName("검색 결과 이름·주소·도로명 주소의 이름 있는 문자와 숫자 문자를 모두 푼다")
    @Test
    void 검색_이름_주소_여러_HTML_문자_풀기() throws Exception {
        List<RestaurantSearchResponseDTO> result = naverSearchService.toRestaurantDTOs(naverResponse(
                "&lt;맛집&gt; &quot;철수&quot;&#39;s &apos;키친&#x27;",
                "서울특별시 A&amp;B동 1-2",
                "서울특별시 C&amp;D로 3 &#39;가&#39;동"));

        RestaurantSearchResponseDTO dto = result.get(0);
        assertEquals("<맛집> \"철수\"'s '키친'", dto.getTitle());
        assertEquals("서울특별시 A&B동 1-2", dto.getAddress());
        assertEquals("서울특별시 C&D로 3 '가'동", dto.getRoadAddress());
    }

    @DisplayName("이미 &인 이름은 그대로 두고, 두 번 감싼 &amp;amp;는 한 번만 푼다")
    @Test
    void 검색_이름_두번_풀지_않음() throws Exception {
        List<RestaurantSearchResponseDTO> already = naverSearchService.toRestaurantDTOs(naverResponse(
                "EU 피자&파스타 서면본점", "부산 A&B동", "부산 C&D로"));
        List<RestaurantSearchResponseDTO> doubled = naverSearchService.toRestaurantDTOs(naverResponse(
                "EU 피자&amp;amp;파스타", "부산 A&amp;amp;B동", "부산 C&amp;lt;D로"));

        assertEquals("EU 피자&파스타 서면본점", already.get(0).getTitle());
        assertEquals("부산 A&B동", already.get(0).getAddress());
        assertEquals("부산 C&D로", already.get(0).getRoadAddress());
        assertEquals("EU 피자&amp;파스타", doubled.get(0).getTitle());
        assertEquals("부산 A&amp;B동", doubled.get(0).getAddress());
        assertEquals("부산 C&lt;D로", doubled.get(0).getRoadAddress());
    }

    @DisplayName("풀린 &lt;b&gt;는 태그로 보고 지우지 않는다 (태그 제거 뒤 한 번 풀기)")
    @Test
    void 태그_제거_뒤_풀기_순서() throws Exception {
        List<RestaurantSearchResponseDTO> result = naverSearchService.toRestaurantDTOs(naverResponse(
                "<b>&lt;b&gt;</b>식당", "주소", "도로명"));

        assertEquals("<b>식당", result.get(0).getTitle());
    }

    @DisplayName("한 번 풀기 도구: null·빈 글자·HTML 문자 없는 글자는 그대로, &apos;는 한 번만 푼다")
    @Test
    void 한번_풀기_도구_경계값() {
        assertNull(HtmlTextUtil.unescapeOnce(null));
        assertEquals("", HtmlTextUtil.unescapeOnce(""));
        assertEquals("맛있는 치킨집", HtmlTextUtil.unescapeOnce("맛있는 치킨집"));
        assertEquals("A & B", HtmlTextUtil.unescapeOnce("A & B"));
        assertEquals("'", HtmlTextUtil.unescapeOnce("&apos;"));
        assertEquals("&apos;", HtmlTextUtil.unescapeOnce("&amp;apos;"));
        assertEquals("&#39;", HtmlTextUtil.unescapeOnce("&amp;#39;"));
    }
}
