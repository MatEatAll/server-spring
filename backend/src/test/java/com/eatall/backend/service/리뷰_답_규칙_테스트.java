package com.eatall.backend.service;

import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.converter.ReviewConverter;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ReviewQuestion;
import com.eatall.backend.domain.mapping.ReviewAnswer;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * #229 리뷰 선택형 답 규칙(ReviewAnswerRules·ReviewQuestion)과 응답 변환(ReviewConverter)의 단위 규칙.
 * 흐름·DB는 web/controller/ReviewAnswersApiTest가 본다.
 */
@DisplayName("리뷰 선택형 답 규칙 (#229)")
class 리뷰_답_규칙_테스트 {

    // ---- 허용 목록 ----

    @Test
    @DisplayName("허용 목록은 이슈 표의 질문 13개·답과 같고, 순서가 응답 순서다")
    void 허용_목록() {
        assertThat(Arrays.stream(ReviewQuestion.values()).map(Enum::name)).containsExactly(
                "EAT_WAY", "PARKING", "ATMOSPHERE", "SEAT", "TABLE_SIZE", "TABLE_GAP", "VOICE",
                "SERVICE", "TASTE", "DISTANCE", "LIGHTING", "PACKAGING", "AMOUNT");
        assertThat(ReviewQuestion.EAT_WAY.getAnswers()).containsExactlyInAnyOrder("VISIT", "DELIVERY", "TAKEOUT");
        assertThat(ReviewQuestion.PARKING.getAnswers()).containsExactlyInAnyOrder("YES", "NO");
        assertThat(ReviewQuestion.ATMOSPHERE.getAnswers()).containsExactlyInAnyOrder("BAD", "NORMAL", "GOOD");
        assertThat(ReviewQuestion.SEAT.getAnswers()).containsExactlyInAnyOrder("BAR", "STANDING", "FLOOR");
        assertThat(ReviewQuestion.TABLE_SIZE.getAnswers()).containsExactlyInAnyOrder("NARROW", "NORMAL", "WIDE");
        assertThat(ReviewQuestion.TABLE_GAP.getAnswers()).containsExactlyInAnyOrder("NARROW", "NORMAL", "WIDE");
        assertThat(ReviewQuestion.VOICE.getAnswers()).containsExactlyInAnyOrder("QUIET", "NORMAL", "LOUD");
        assertThat(ReviewQuestion.SERVICE.getAnswers()).containsExactlyInAnyOrder("BAD", "GOOD");
        assertThat(ReviewQuestion.TASTE.getAnswers()).containsExactlyInAnyOrder("BAD", "GOOD");
        assertThat(ReviewQuestion.DISTANCE.getAnswers()).containsExactlyInAnyOrder("CLOSE", "PROPER", "FAR");
        assertThat(ReviewQuestion.LIGHTING.getAnswers()).containsExactlyInAnyOrder("DARK", "SOFT", "BRIGHT");
        assertThat(ReviewQuestion.PACKAGING.getAnswers()).containsExactlyInAnyOrder("LEAKED", "INTACT");
        assertThat(ReviewQuestion.AMOUNT.getAnswers()).containsExactlyInAnyOrder("SMALL", "NORMAL", "LARGE");
        assertThat(ReviewQuestion.OWNER_ONLY_QUESTIONS).isEqualTo(Set.of("TASTE", "SERVICE"));
        assertThat(ReviewQuestion.NOT_COUNTED_QUESTIONS).isEqualTo(Set.of("EAT_WAY", "SEAT"));
    }

    // ---- 검사 ----

    @Test
    @DisplayName("맞춘 값(앞뒤 공백 제거 + 대문자)을 돌려주고 요청 순서를 지킨다")
    void 맞춘_값() {
        List<ReviewAnswerRules.Pair> result = ReviewAnswerRules.validate(
                List.of(item(" taste", "good "), item("Parking", "yes")), Map.of());

        assertThat(result).containsExactly(new ReviewAnswerRules.Pair("TASTE", "GOOD"), new ReviewAnswerRules.Pair("PARKING", "YES"));
    }

    @Test
    @DisplayName("null이면 빈 목록, 빈 배열이면 빈 목록")
    void null과_빈배열() {
        assertThat(ReviewAnswerRules.validate(null, Map.of())).isEmpty();
        assertThat(ReviewAnswerRules.validate(List.of(), Map.of())).isEmpty();
    }

    @Test
    @DisplayName("모르는 질문·빈 질문·null 질문·null 원소는 REVIEW400-3")
    void 모르는_질문() {
        assertCode(List.of(item("FOO", "YES")), Map.of(), "REVIEW400-3");
        assertCode(List.of(item("  ", "YES")), Map.of(), "REVIEW400-3");
        assertCode(List.of(item(null, "YES")), Map.of(), "REVIEW400-3");
        List<ReviewRequestDTO.AnswerItem> withNull = new ArrayList<>();
        withNull.add(null);
        assertCode(withNull, Map.of(), "REVIEW400-3");
    }

    @Test
    @DisplayName("질문에 맞지 않는 답·null 답은 REVIEW400-4 (다른 질문의 답도 안 됨)")
    void 맞지_않는_답() {
        assertCode(List.of(item("PARKING", "MAYBE")), Map.of(), "REVIEW400-4");
        assertCode(List.of(item("PARKING", null)), Map.of(), "REVIEW400-4");
        assertCode(List.of(item("SEAT", "GOOD")), Map.of(), "REVIEW400-4");
    }

    @Test
    @DisplayName("같은 질문 두 번은 답이 같아도 REVIEW400-5, 맞춘 뒤 비교")
    void 중복() {
        assertCode(List.of(item("PARKING", "YES"), item("PARKING", "YES")), Map.of(), "REVIEW400-5");
        assertCode(List.of(item("PARKING", "YES"), item(" parking", "NO")), Map.of(), "REVIEW400-5");
    }

    @Test
    @DisplayName("원소마다 질문 → 중복 → 답 순서로 보고, 앞 원소의 오류가 먼저다")
    void 검사_순서() {
        assertCode(List.of(item("PARKING", "MAYBE"), item("FOO", "X")), Map.of(), "REVIEW400-4");
        assertCode(List.of(item("PARKING", "YES"), item("PARKING", "MAYBE")), Map.of(), "REVIEW400-5");
    }

    @Test
    @DisplayName("목록 밖 질문·답도 이 리뷰에 같은 (질문, 답)이 저장돼 있으면 허용, 답이 다르면 거절")
    void 저장된_같은_값은_허용() {
        Map<String, String> stored = Map.of("OLDQ", "X", "PARKING", "OLD");

        assertThat(ReviewAnswerRules.validate(List.of(item("oldq", "x"), item("PARKING", "OLD")), stored))
                .containsExactly(new ReviewAnswerRules.Pair("OLDQ", "X"), new ReviewAnswerRules.Pair("PARKING", "OLD"));
        assertCode(List.of(item("OLDQ", "Y")), stored, "REVIEW400-3");
        assertCode(List.of(item("PARKING", "MAYBE")), stored, "REVIEW400-4");
        assertCode(List.of(item("OLDQ", null)), stored, "REVIEW400-3");
    }

    // ---- '답이 있다' 판정 ----

    @Test
    @DisplayName("EAT_WAY·SEAT만 있으면 답 없음, 다른 질문(목록 밖 옛 질문·TASTE 포함)이 하나라도 있으면 답 있음")
    void 답_있음_판정() {
        assertThat(ReviewAnswerRules.hasCountedAnswer(List.of())).isFalse();
        assertThat(ReviewAnswerRules.hasCountedAnswer(List.of("EAT_WAY", "SEAT"))).isFalse();
        assertThat(ReviewAnswerRules.hasCountedAnswer(List.of("EAT_WAY", "PARKING"))).isTrue();
        assertThat(ReviewAnswerRules.hasCountedAnswer(List.of("TASTE"))).isTrue();
        assertThat(ReviewAnswerRules.hasCountedAnswer(List.of("OLDQ"))).isTrue();
        assertThat(ReviewAnswerRules.hasContent(null)).isFalse();
        assertThat(ReviewAnswerRules.hasContent(" \t")).isFalse();
        assertThat(ReviewAnswerRules.hasContent("맛")).isTrue();
    }

    // ---- 응답 변환: 본인 전용·정렬·content ----

    @Test
    @DisplayName("보는 사람이 작성자면 TASTE·SERVICE 포함 전부, 아니면 빠진다. 순서는 목록 순 → 목록 밖 옛 질문 이름 순")
    void 본인_전용과_정렬() {
        User author = User.builder().id(1L).nickname("작성자").build();
        Review review = review(author, "글");
        List<ReviewAnswer> answers = answers(review, "ZOLD", "A", "TASTE", "BAD", "AOLD", "B", "PARKING", "YES",
                "SERVICE", "GOOD", "EAT_WAY", "VISIT");

        assertThat(pairs(ReviewConverter.toInfoDTO(review, List.of(), List.of(), answers, 1L).getAnswers()))
                .containsExactly("EAT_WAY:VISIT", "PARKING:YES", "SERVICE:GOOD", "TASTE:BAD", "AOLD:B", "ZOLD:A");
        assertThat(pairs(ReviewConverter.toInfoDTO(review, List.of(), List.of(), answers, 2L).getAnswers()))
                .containsExactly("EAT_WAY:VISIT", "PARKING:YES", "AOLD:B", "ZOLD:A");
    }

    @Test
    @DisplayName("보는 사람 id가 null이거나 작성자가 탈퇴한 리뷰면 본인이 아니다")
    void viewerId_null이면_본인_아님() {
        User author = User.builder().id(1L).nickname("작성자").build();
        Review review = review(author, "글");
        List<ReviewAnswer> answers = answers(review, "TASTE", "BAD", "PARKING", "YES");
        assertThat(pairs(ReviewConverter.toInfoDTO(review, List.of(), List.of(), answers, null).getAnswers()))
                .containsExactly("PARKING:YES");

        Review withdrawn = review(null, "글");
        assertThat(pairs(ReviewConverter.toInfoDTO(withdrawn, List.of(), List.of(), answers(withdrawn, "SERVICE", "BAD"), 1L)
                .getAnswers())).isEmpty();
    }

    @Test
    @DisplayName("답이 없으면 answers는 [](null 아님), content null은 \"\"로 응답한다(등록·상세 모두)")
    void 빈_답과_content() {
        Review review = review(User.builder().id(1L).build(), null);

        ReviewResponseDTO.Info info = ReviewConverter.toInfoDTO(review, List.of(), List.of(), List.of(), 1L);
        assertThat(info.getAnswers()).isNotNull().isEmpty();
        assertThat(info.getContent()).isEqualTo("");

        ReviewResponseDTO.Create created = ReviewConverter.toCreateDTO(review, List.of(), List.of(), null);
        assertThat(created.getAnswers()).isNotNull().isEmpty();
        assertThat(created.getContent()).isEqualTo("");
    }

    @Test
    @DisplayName("등록 응답은 작성자 본인 것이라 TASTE·SERVICE를 포함한다")
    void 등록_응답은_전부() {
        Review review = review(User.builder().id(1L).build(), "글");

        assertThat(pairs(ReviewConverter.toCreateDTO(review, List.of(), List.of(), answers(review, "TASTE", "GOOD", "PARKING", "NO"))
                .getAnswers())).containsExactly("PARKING:NO", "TASTE:GOOD");
    }

    // ---- 도우미 ----

    private static ReviewRequestDTO.AnswerItem item(String question, String answer) {
        return new ReviewRequestDTO.AnswerItem(question, answer);
    }

    private static void assertCode(List<ReviewRequestDTO.AnswerItem> items, Map<String, String> stored, String code) {
        ReviewExceptionHandler e = catchThrowableOfType(ReviewExceptionHandler.class,
                () -> ReviewAnswerRules.validate(items, stored));
        assertThat(e).as("예외가 나야 함").isNotNull();
        assertThat(e.getErrorReasonHttpStatus().getCode()).isEqualTo(code);
    }

    private static Review review(User author, String content) {
        Marker marker = Marker.builder().id(10L).name("식당").build();
        return Review.builder().id(100L).marker(marker).user(author).content(content).liked(false).disliked(false).build();
    }

    private static List<ReviewAnswer> answers(Review review, String... pairs) {
        List<ReviewAnswer> result = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            result.add(ReviewAnswer.builder().review(review).question(pairs[i]).answer(pairs[i + 1]).build());
        }
        return result;
    }

    private static List<String> pairs(List<ReviewResponseDTO.Answer> answers) {
        return answers.stream().map(a -> a.getQuestion() + ":" + a.getAnswer()).toList();
    }
}
