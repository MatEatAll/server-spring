package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReviewRepository extends JpaRepository<Review, Long> {
    /**
     * 특정 마커의 모든 리뷰 조회
     * 작성자(닉네임·프로필 사진)를 함께 가져와 작성자마다 추가 조회가 생기지 않게 한다. 탈퇴한 작성자(user null) 리뷰도 포함하도록 LEFT JOIN.
     */
    @Query("SELECT r FROM Review r LEFT JOIN FETCH r.user WHERE r.marker.id = :markerId ORDER BY r.createdAt DESC")
    List<Review> findByMarkerIdOrderByCreatedAtDesc(@Param("markerId") Long markerId);

    /**
     * 특정 사용자의 모든 리뷰 조회
     */
    @Query("SELECT r FROM Review r WHERE r.user.id = :userId ORDER BY r.createdAt DESC")
    List<Review> findByUserIdOrderByCreatedAtDesc(@Param("userId") Long userId);

    /**
     * 특정 마커의 리뷰 개수 조회
     */
    @Query("SELECT COUNT(r) FROM Review r WHERE r.marker.id = :markerId")
    Long countByMarkerId(@Param("markerId") Long markerId);

    /**
     * 리뷰 ID와 사용자 ID로 리뷰 조회 (권한 확인용)
     */
    @Query("SELECT r FROM Review r WHERE r.id = :reviewId AND r.user.id = :userId")
    Optional<Review> findByIdAndUserId(@Param("reviewId") Long reviewId, @Param("userId") Long userId);

    /**
     * 리뷰 ID로 리뷰 본체와 MapParticipation 동시 조회
     */
    @Query("SELECT new com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto(r, p) FROM Review r LEFT JOIN MapParticipation p ON p.map.id = r.marker.map.id AND p.user.id = :userId WHERE r.id = :reviewId")
    Optional<ReviewWithParticipationDto> findByIdWithUserParticipation(@Param("reviewId") Long reviewId, @Param("userId") Long userId);

    /**
     * 특정 마커의 좋아요 개수 조회
     */
    @Query("SELECT COUNT(r) FROM Review r WHERE r.marker.id = :markerId AND r.liked = true")
    Long countLikedByMarkerId(@Param("markerId") Long markerId);

    /**
     * 특정 마커의 싫어요 개수 조회
     */
    @Query("SELECT COUNT(r) FROM Review r WHERE r.marker.id = :markerId AND r.disliked = true")
    Long countDislikedByMarkerId(@Param("markerId") Long markerId);

    /**
     * 회원 탈퇴 전 정리(#212): 그 회원이 쓴 리뷰를 지우지 않고 작성자만 비운다(지운 마커 위 리뷰 포함).
     * 리뷰 응답은 작성자가 없으면 userId null, userNickname "존재하지 않는 회원입니다", profileImage null로 나간다.
     * @return 작성자를 비운 리뷰 수
     */
    @Modifying
    @Query("UPDATE Review r SET r.user = null WHERE r.user.id = :userId")
    int clearUserByUserId(@Param("userId") Long userId);

    /**
     * 회원 탈퇴 contents=DELETE(#227): 그 회원이 쓴 리뷰 행 삭제(지운 마커 위 리뷰 포함).
     * 사진·태그·답 행은 먼저 지워 둔다(ReviewPictureRepository·ReviewCategoryRepository·ReviewAnswerRepository.deleteAllOfReviewsByUserId).
     * @return 지운 리뷰 수
     */
    @Modifying
    @Query("DELETE FROM Review r WHERE r.user.id = :userId")
    int deleteAllByUserId(@Param("userId") Long userId);

    /**
     * 내 글 개수(#227 GET /api/user/me/content-counts): 내가 쓴 리뷰 전부(지운 마커 위 리뷰 포함)
     */
    @Query("SELECT COUNT(r) FROM Review r WHERE r.user.id = :userId")
    long countAllByUserId(@Param("userId") Long userId);
}
