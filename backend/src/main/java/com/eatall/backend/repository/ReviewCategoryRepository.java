package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.ReviewCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReviewCategoryRepository extends JpaRepository<ReviewCategory, Long> {
    /**
     * 특정 리뷰의 모든 카테고리 조회
     */
    @Query("SELECT rc FROM ReviewCategory rc WHERE rc.review.id = :reviewId")
    List<ReviewCategory> findByReviewId(@Param("reviewId") Long reviewId);

    /**
     * 특정 리뷰의 모든 카테고리 삭제
     */
    @Modifying
    @Query("DELETE FROM ReviewCategory rc WHERE rc.review.id = :reviewId")
    void deleteByReviewId(@Param("reviewId") Long reviewId);

    List<ReviewCategory> findByReviewIdIn(List<Long> reviewIds);
}
