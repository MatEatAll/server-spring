package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.Review;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * 리뷰 선택형 평가 답 한 개 (#229). 리뷰 1 : 답 N, 한 리뷰에 같은 질문은 하나(유일 제약).
 * - question·answer는 enum 칸이 아닌 글자 칸(varchar 50)이다. 허용 목록은 코드(ReviewQuestion)가 검사하고,
 *   목록이 바뀌어도 DB 칸은 바꾸지 않는다(#133 enum 칸 위험 회피).
 * - 지우는 때: 리뷰 엔티티 삭제(cascade·orphanRemoval), 탈퇴 '모두 지우기'의 대량 삭제(UserWithdrawalCleaner),
 *   그 밖의 리뷰 대량 삭제에 대비해 외래 키 ON DELETE CASCADE.
 * - users를 참조하지 않으므로 탈퇴 '남기기'에서는 리뷰와 함께 그대로 남는다.
 */
@Entity
@Table(name = "review_answer",
        uniqueConstraints = @UniqueConstraint(name = "uk_review_answer_review_question", columnNames = {"review_id", "question"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ReviewAnswer extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Review review;

    @Column(name = "question", length = 50, nullable = false)
    private String question;

    @Column(name = "answer", length = 50, nullable = false)
    private String answer;

    public void setReview(Review review) {
        this.review = review;
    }

    /** 같은 질문의 답만 바꾼다(수정 때 행을 지우고 새로 넣지 않아 유일 제약과 저장 순서 충돌을 피한다) */
    public void changeAnswer(String answer) {
        this.answer = answer;
    }
}
