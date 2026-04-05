package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.ReviewPicture;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReviewPictureRepository extends JpaRepository<ReviewPicture, Long> {

    /**
     * 특정 리뷰의 모든 사진 조회
     */
    @Query("SELECT rp FROM ReviewPicture rp WHERE rp.review.id = :reviewId ORDER BY rp.id")
    List<ReviewPicture> findByReviewIdOrderById(@Param("reviewId") Long reviewId);

    /**
     * 특정 리뷰의 모든 사진 삭제
     */
    @Modifying
    @Query("DELETE FROM ReviewPicture rp WHERE rp.review.id = :reviewId")
    void deleteByReviewId(@Param("reviewId") Long reviewId);

    List<ReviewPicture> findByReviewIdIn(List<Long> reviewIds);
}