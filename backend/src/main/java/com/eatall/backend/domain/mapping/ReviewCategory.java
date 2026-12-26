package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.ReviewTag;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ReviewCategory extends BaseEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "review_id", nullable = false)
    private Review review;

    // MySQL enum 칸이면 ReviewTag에 값을 더할 때마다 DB가 새 값을 거절한다(#133). 이름을 글자 칸(varchar 50)에 저장한다.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "tag", length = 50)
    private ReviewTag tag;

    public void setReview(Review review) {
        this.review = review;
    }
}
