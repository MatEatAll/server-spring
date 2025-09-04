package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.ReviewTag;
import jakarta.persistence.*;
import lombok.*;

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

    @Enumerated(EnumType.STRING)
    private ReviewTag tag;

    public void setReview(Review review) {
        this.review = review;
    }
}
