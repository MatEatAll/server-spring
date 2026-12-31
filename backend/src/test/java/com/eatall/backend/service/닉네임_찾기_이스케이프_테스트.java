package com.eatall.backend.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #221 지도 소유자 찾기의 LIKE 이스케이프. 이스케이프 문자는 '!'(MySQL에서 '\'는 문자열 안에서 다시 해석될 수 있어 피함).
 */
@DisplayName("지도 소유자 찾기 LIKE 이스케이프 (#221)")
class 닉네임_찾기_이스케이프_테스트 {

    @Test
    @DisplayName("%, _, ! 앞에 ! 를 붙이고 나머지 글자는 그대로 둔다")
    void 특수문자_이스케이프() {
        assertThat(MapService.escapeLike("50%")).isEqualTo("50!%");
        assertThat(MapService.escapeLike("a_b")).isEqualTo("a!_b");
        assertThat(MapService.escapeLike("와!맛")).isEqualTo("와!!맛");
        assertThat(MapService.escapeLike("!%_")).isEqualTo("!!!%!_");
        assertThat(MapService.escapeLike("민트 라떼\\")).isEqualTo("민트 라떼\\");
    }
}
