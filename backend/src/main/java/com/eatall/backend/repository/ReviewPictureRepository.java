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

    /**
     * 회원 탈퇴 contents=DELETE(#227): 그 회원이 쓴 모든 리뷰(지운 마커 위 포함)의 사진 주소. 파일은 커밋 뒤 지운다.
     */
    @Query("SELECT rp.picture FROM ReviewPicture rp WHERE rp.review.user.id = :userId")
    List<String> findPictureUrlsByReviewUserId(@Param("userId") Long userId);

    /**
     * 회원 탈퇴 contents=DELETE(#227): 그 회원이 쓴 모든 리뷰의 사진 행 삭제. 리뷰 행보다 먼저 지운다.
     * @return 지운 사진 행 수
     */
    @Modifying
    @Query("DELETE FROM ReviewPicture rp WHERE rp.review.id IN (SELECT r.id FROM Review r WHERE r.user.id = :userId)")
    int deleteAllOfReviewsByUserId(@Param("userId") Long userId);
}