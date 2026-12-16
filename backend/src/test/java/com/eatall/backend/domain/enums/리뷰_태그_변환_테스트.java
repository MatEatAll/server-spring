package com.eatall.backend.domain.enums;

import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 리뷰 수정(PUT /api/reviews/{reviewId})에서 태그 이름을 보내면 400이 나던 문제(#155)의 회귀 테스트.
 */
@DisplayName("리뷰 태그 변환")
class 리뷰_태그_변환_테스트 {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    @DisplayName("수정 요청의 태그 이름을 받는다 (모바일팀 재현 요청 그대로)")
    void updateWithTagNames() throws Exception {
        String body = "{\"content\":\"[QA] dislike\",\"disliked\":true,\"imageUrls\":[],\"liked\":false,"
                + "\"tags\":[\"UNCOMFORTABLE_SPACE\",\"UNFRIENDLY\"]}";

        ReviewRequestDTO.Update dto = objectMapper.readValue(body, ReviewRequestDTO.Update.class);

        assertThat(dto.getTags()).containsExactly(ReviewTag.UNCOMFORTABLE_SPACE, ReviewTag.UNFRIENDLY);
    }

    @Test
    @DisplayName("수정 요청의 태그 번호(정수·문자열)도 계속 받는다")
    void updateWithTagCodes() throws Exception {
        String body = "{\"content\":\"내용\",\"tags\":[1,\"4\"]}";

        ReviewRequestDTO.Update dto = objectMapper.readValue(body, ReviewRequestDTO.Update.class);

        assertThat(dto.getTags()).containsExactly(ReviewTag.UNCOMFORTABLE_SPACE, ReviewTag.UNFRIENDLY);
    }

    @Test
    @DisplayName("번호 문자열과 이름(대소문자 무관)을 모두 태그로 바꾼다")
    void fromText() {
        assertThat(ReviewTag.fromText("7")).isEqualTo(ReviewTag.BAD_HYGIENE);
        assertThat(ReviewTag.fromText(" bad_taste ")).isEqualTo(ReviewTag.BAD_TASTE);
    }

    @Test
    @DisplayName("없는 번호나 이름은 거절한다")
    void invalidTag() {
        assertThatThrownBy(() -> ReviewTag.fromText("99")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewTag.fromText("NOT_A_TAG")).isInstanceOf(IllegalArgumentException.class);
    }

    // ===== #133 추천 태그 8~14 =====

    @Test
    @DisplayName("비추천 태그 1~7의 번호·이름은 바뀌지 않는다 (#133)")
    void dislikeTagsUnchanged() {
        assertThat(ReviewTag.fromCode(1)).isEqualTo(ReviewTag.UNCOMFORTABLE_SPACE);
        assertThat(ReviewTag.fromCode(2)).isEqualTo(ReviewTag.BAD_TASTE);
        assertThat(ReviewTag.fromCode(3)).isEqualTo(ReviewTag.SMALL_FOOD_QUANTITY);
        assertThat(ReviewTag.fromCode(4)).isEqualTo(ReviewTag.UNFRIENDLY);
        assertThat(ReviewTag.fromCode(5)).isEqualTo(ReviewTag.TOO_EXPENSIVE);
        assertThat(ReviewTag.fromCode(6)).isEqualTo(ReviewTag.LONG_COOKING_TIME);
        assertThat(ReviewTag.fromCode(7)).isEqualTo(ReviewTag.BAD_HYGIENE);
        // 선언 순서도 그대로 (ORDINAL 저장으로 바뀌는 일이 생겨도 기존 값이 밀리지 않도록 새 태그는 뒤에만 붙인다)
        assertThat(ReviewTag.values()).startsWith(
                ReviewTag.UNCOMFORTABLE_SPACE, ReviewTag.BAD_TASTE, ReviewTag.SMALL_FOOD_QUANTITY,
                ReviewTag.UNFRIENDLY, ReviewTag.TOO_EXPENSIVE, ReviewTag.LONG_COOKING_TIME, ReviewTag.BAD_HYGIENE);
    }

    @Test
    @DisplayName("추천 태그 8~14를 번호(정수·문자열)와 이름으로 받는다 (#133 모바일팀 확정 목록)")
    void recommendTags() {
        String[][] expected = {
                {"8", "GOOD_ATMOSPHERE"},
                {"9", "GOOD_TASTE"},
                {"10", "LARGE_FOOD_QUANTITY"},
                {"11", "FRIENDLY"},
                {"12", "REASONABLE_PRICE"},
                {"13", "QUICK_SERVING"},
                {"14", "GOOD_HYGIENE"},
        };
        for (String[] row : expected) {
            ReviewTag byName = ReviewTag.valueOf(row[1]);
            assertThat(ReviewTag.fromCode(Integer.parseInt(row[0]))).isEqualTo(byName);
            assertThat(ReviewTag.fromText(row[0])).isEqualTo(byName);
            assertThat(ReviewTag.fromText(row[1].toLowerCase())).isEqualTo(byName);
            assertThat(ReviewTag.from(Integer.parseInt(row[0]))).isEqualTo(byName);
        }
        assertThat(ReviewTag.values()).hasSize(14);
    }

    @Test
    @DisplayName("수정 요청에 추천 태그 이름·번호를 보내면 그대로 읽는다 (#133)")
    void updateWithRecommendTags() throws Exception {
        String body = "{\"content\":\"좋아요\",\"liked\":true,\"disliked\":false,"
                + "\"tags\":[\"GOOD_ATMOSPHERE\",\"FRIENDLY\",14,\"9\"]}";

        ReviewRequestDTO.Update dto = objectMapper.readValue(body, ReviewRequestDTO.Update.class);

        assertThat(dto.getTags()).containsExactly(
                ReviewTag.GOOD_ATMOSPHERE, ReviewTag.FRIENDLY, ReviewTag.GOOD_HYGIENE, ReviewTag.GOOD_TASTE);
    }

    @Test
    @DisplayName("14 다음 번호(15)는 여전히 없는 태그로 거절한다 (#133)")
    void codeAfterRecommendTagsIsInvalid() {
        assertThatThrownBy(() -> ReviewTag.fromCode(15)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewTag.fromText("0")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("응답 JSON에서 태그는 이름으로 나간다 (#133)")
    void serializeAsName() throws Exception {
        assertThat(objectMapper.writeValueAsString(java.util.List.of(ReviewTag.GOOD_TASTE, ReviewTag.BAD_TASTE)))
                .isEqualTo("[\"GOOD_TASTE\",\"BAD_TASTE\"]");
    }
}
