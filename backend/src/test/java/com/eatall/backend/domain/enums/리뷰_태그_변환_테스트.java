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
}
