package com.eatall.backend.domain.enums;

import com.eatall.backend.util.EnumText;

import java.util.Comparator;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * 리뷰 선택형 평가 질문과 질문마다 고를 수 있는 답 (#229).
 * - DB(review_answer)에는 이 enum이 아니라 질문·답 문자열로 저장한다. 그래서 상수를 빼거나 더해도 DB 칸은 바뀌지 않고,
 *   목록에서 빠진 옛 질문·답도 저장된 행은 그대로 읽힌다.
 * - 상수 순서가 응답 answers의 순서다(목록 밖 옛 질문은 그 뒤에 이름 순).
 * - 새 질문·답은 앱과 맞춰 더한다. 기존 이름은 바꾸지 않는다(저장된 행과 안 맞게 된다).
 */
public enum ReviewQuestion {
    /** 먹은 방법 */
    EAT_WAY("VISIT", "DELIVERY", "TAKEOUT"),
    /** 주차장 */
    PARKING("YES", "NO"),
    /** 분위기 */
    ATMOSPHERE("BAD", "NORMAL", "GOOD"),
    /** 자리 종류 */
    SEAT("BAR", "STANDING", "FLOOR"),
    /** 테이블 크기 */
    TABLE_SIZE("NARROW", "NORMAL", "WIDE"),
    /** 옆자리 간격 */
    TABLE_GAP("NARROW", "NORMAL", "WIDE"),
    /** 말할 때 목소리 */
    VOICE("QUIET", "NORMAL", "LOUD"),
    /** 응대 (작성자 본인에게만 보임) */
    SERVICE("BAD", "GOOD"),
    /** 맛 (작성자 본인에게만 보임) */
    TASTE("BAD", "GOOD"),
    /** 앞사람과 거리 */
    DISTANCE("CLOSE", "PROPER", "FAR"),
    /** 조명 */
    LIGHTING("DARK", "SOFT", "BRIGHT"),
    /** 담긴 상태(배달·포장) */
    PACKAGING("LEAKED", "INTACT"),
    /** 양(배달·포장) */
    AMOUNT("SMALL", "NORMAL", "LARGE");

    /**
     * 작성자 본인이 받는 응답에만 넣는 질문 이름.
     * 허용 목록(상수)에서 질문을 빼도 이 집합에서는 빼지 않는다(저장된 옛 답에도 규칙이 계속 적용되게).
     */
    public static final Set<String> OWNER_ONLY_QUESTIONS = Set.of("TASTE", "SERVICE");

    /**
     * '답이 있다'(글 없이 저장 가능) 판정에서 빼는 질문 이름. 이것만 있으면 답이 없는 것으로 본다.
     * 허용 목록(상수)에서 질문을 빼도 이 집합에서는 빼지 않는다.
     */
    public static final Set<String> NOT_COUNTED_QUESTIONS = Set.of("EAT_WAY", "SEAT");

    /** 응답 정렬: 목록 안 질문은 상수 순서, 목록 밖 옛 질문은 그 뒤에 이름 순 */
    public static final Comparator<String> RESPONSE_ORDER = Comparator
            .comparingInt((String question) -> from(question).map(Enum::ordinal).orElse(Integer.MAX_VALUE))
            .thenComparing(Comparator.naturalOrder());

    private final Set<String> answers;

    ReviewQuestion(String... answers) {
        this.answers = Set.of(answers);
    }

    public Set<String> getAnswers() {
        return answers;
    }

    /** 맞춘 값(대문자) 답이 이 질문의 목록에 있는지 */
    public boolean allows(String normalizedAnswer) {
        return normalizedAnswer != null && answers.contains(normalizedAnswer);
    }

    /** 질문 이름 해석: 앞뒤 공백 무시, 대소문자 무관. 없으면 빈 값 */
    public static Optional<ReviewQuestion> from(String text) {
        return EnumText.parse(ReviewQuestion.class, text);
    }

    /** 질문·답 값 맞추기: 앞뒤 공백 제거 + 대문자. null은 null */
    public static String normalize(String text) {
        return text == null ? null : text.strip().toUpperCase(Locale.ROOT);
    }
}
