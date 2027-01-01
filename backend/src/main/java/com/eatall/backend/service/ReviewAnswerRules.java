package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.domain.enums.ReviewQuestion;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 리뷰 선택형 답 규칙 (#229, 설계 10-design.md §2-2~§2-5·§2-7).
 * 저장소에 접근하지 않는 순수 규칙만 둔다. TASTE·SERVICE 본인 전용 필터는 모든 응답이 지나는 ReviewConverter에 있다.
 */
public final class ReviewAnswerRules {

    private ReviewAnswerRules() {
    }

    /** 맞춘(앞뒤 공백 제거 + 대문자) 질문·답 한 쌍 */
    public record Pair(String question, String answer) {
    }

    /**
     * 요청 답을 검사하고 맞춘 값 목록을 돌려준다. 배열 앞에서부터 한 원소씩 보고 처음 걸린 오류 하나만 던진다.
     * 원소마다: 질문 확인(REVIEW400-3) → 같은 질문 중복(REVIEW400-5) → 답 확인(REVIEW400-4).
     * 목록에 없는 질문·답이라도 이 리뷰에 지금 (질문, 답)이 그대로 저장돼 있으면 허용한다(수정에서만 의미 있음).
     *
     * @param items  요청 answers. null이면 빈 목록(호출하는 쪽이 '유지'와 구분한다)
     * @param stored 이 리뷰에 지금 저장된 질문 → 답. 등록이면 빈 Map
     */
    public static List<Pair> validate(List<ReviewRequestDTO.AnswerItem> items, Map<String, String> stored) {
        if (items == null) {
            return List.of();
        }
        Set<String> seen = new HashSet<>();
        List<Pair> result = new ArrayList<>(items.size());
        for (ReviewRequestDTO.AnswerItem item : items) {
            String question = item == null ? null : ReviewQuestion.normalize(item.getQuestion());
            String answer = item == null ? null : ReviewQuestion.normalize(item.getAnswer());
            Optional<ReviewQuestion> known = ReviewQuestion.from(question);
            boolean sameAsStored = question != null && answer != null && answer.equals(stored.get(question));

            if (known.isEmpty() && !sameAsStored) {
                throw new ReviewExceptionHandler(ErrorStatus.REVIEW_ANSWER_QUESTION_INVALID);
            }
            if (!seen.add(question)) {
                throw new ReviewExceptionHandler(ErrorStatus.REVIEW_ANSWER_DUPLICATED);
            }
            if (known.isPresent() && !known.get().allows(answer) && !sameAsStored) {
                throw new ReviewExceptionHandler(ErrorStatus.REVIEW_ANSWER_VALUE_INVALID);
            }
            result.add(new Pair(question, answer));
        }
        return result;
    }

    /** '답이 있다': EAT_WAY·SEAT가 아닌 질문이 하나라도 있으면 true(목록 밖 옛 질문도 답으로 센다) */
    public static boolean hasCountedAnswer(Collection<String> questions) {
        return questions.stream().anyMatch(q -> q != null && !ReviewQuestion.NOT_COUNTED_QUESTIONS.contains(q));
    }

    /** 글이 있다: null이 아니고 공백뿐이 아님 */
    public static boolean hasContent(String content) {
        return content != null && !content.isBlank();
    }
}
