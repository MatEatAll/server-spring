package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.ReviewAnswer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ReviewAnswerRepository extends JpaRepository<ReviewAnswer, Long> {

    /** 리뷰 한 개의 답 (#229 단건 조회) */
    @Query("SELECT ra FROM ReviewAnswer ra WHERE ra.review.id = :reviewId")
    List<ReviewAnswer> findByReviewId(@Param("reviewId") Long reviewId);

    /** 여러 리뷰의 답을 한 번에 (#229 마커별·내 리뷰 목록) */
    @Query("SELECT ra FROM ReviewAnswer ra WHERE ra.review.id IN :reviewIds")
    List<ReviewAnswer> findByReviewIdIn(@Param("reviewIds") List<Long> reviewIds);

    /**
     * 회원 탈퇴 contents=DELETE(#227·#229): 그 회원이 쓴 모든 리뷰의 답 행 삭제. 리뷰 행보다 먼저 지운다
     * (대량 DELETE라 엔티티 cascade가 안 먹는다. 빠지면 외래 키 ON DELETE CASCADE가 없는 DB에서 탈퇴가 실패한다).
     * @return 지운 답 행 수
     */
    @Modifying
    @Query("DELETE FROM ReviewAnswer ra WHERE ra.review.id IN (SELECT r.id FROM Review r WHERE r.user.id = :userId)")
    int deleteAllOfReviewsByUserId(@Param("userId") Long userId);
}
