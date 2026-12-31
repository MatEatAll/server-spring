package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.enums.MapAuthority;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MarkerRepository extends JpaRepository<Marker, Long> {

    // ======================== 활성 마커 조회 (기본 - 삭제되지 않은 것만) ========================

    // 특정 지도의 활성 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.map.id = :mapId AND m.isDeleted = false")
    List<Marker> findActiveByMapId(@Param("mapId") Long mapId);

    // 마커 조회시 리뷰까지 한번에 조회
    // 등록자가 탈퇴한 마커(user null)도 목록에 남도록 작성자는 LEFT JOIN으로 읽는다(#212)
    @Query("SELECT DISTINCT m FROM Marker m " +
            "LEFT JOIN FETCH m.reviews " +
            "LEFT JOIN FETCH m.user " +
            "WHERE m.map.id = :mapId AND m.isDeleted = false")
    List<Marker> findActiveByMapIdWithReviews(@Param("mapId") Long mapId);

    // 특정 지도의 특정 사용자 활성 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.map.id = :mapId AND m.user.id = :userId AND m.isDeleted = false")
    List<Marker> findActiveByMapIdAndUserId(@Param("mapId") Long mapId, @Param("userId") Long userId);

    // 특정 사용자의 모든 활성 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.user.id = :userId AND m.isDeleted = false")
    List<Marker> findActiveByUserId(@Param("userId") Long userId);

    // 마커 ID로 활성 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.id = :id AND m.isDeleted = false")
    Optional<Marker> findActiveById(@Param("id") Long id);

    // 마커 ID로 활성 마커 및 사용자 권한 동시 조회
    @Query("SELECT new com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto(m, p) FROM Marker m LEFT JOIN MapParticipation p ON p.map.id = m.map.id AND p.user.id = :userId WHERE m.id = :markerId AND m.isDeleted = false")
    Optional<MarkerWithParticipationDto> findActiveByIdWithUserParticipation(@Param("markerId") Long markerId, @Param("userId") Long userId);

    // 마커 ID와 사용자 ID로 활성 마커 조회 (권한 체크용)
    @Query("SELECT m FROM Marker m WHERE m.id = :markerId AND m.user.id = :userId AND m.isDeleted = false")
    Optional<Marker> findActiveByIdAndUserId(@Param("markerId") Long markerId, @Param("userId") Long userId);

    // 특정 지도에서 음식 카테고리별 활성 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.map.id = :mapId AND m.foodCategory = :foodCategory AND m.isDeleted = false")
    List<Marker> findActiveByMapIdAndFoodCategory(@Param("mapId") Long mapId,
                                                  @Param("foodCategory") FoodType foodCategory);

    // 특정 지도의 활성 마커 개수 조회
    @Query("SELECT COUNT(m) FROM Marker m WHERE m.map.id = :mapId AND m.isDeleted = false")
    long countActiveByMapId(@Param("mapId") Long mapId);

    // 특정 지도에서 활성 마커 존재 여부 확인
    @Query("SELECT COUNT(m) > 0 FROM Marker m WHERE m.map.id = :mapId AND m.id = :markerId AND m.isDeleted = false")
    boolean existsActiveByMapIdAndId(@Param("mapId") Long mapId, @Param("markerId") Long markerId);

    // 특정 지도에서 도로명 주소 중복 확인 (활성 마커만)
    @Query("SELECT COUNT(m) > 0 FROM Marker m WHERE m.map.id = :mapId AND m.roadAddress = :roadAddress AND m.isDeleted = false")
    boolean existsActiveByMapIdAndRoadAddress(@Param("mapId") Long mapId, @Param("roadAddress") String roadAddress);

    // 특정 지도에서 같은 저장 주소인 활성 마커의 이름 목록 (중복 판정용, #196).
    // 거르는 조건은 existsActiveByMapIdAndRoadAddress와 같고, 이름 비교는 서비스에서 MarkerNameMatcher로 한다.
    @Query("SELECT m.name FROM Marker m WHERE m.map.id = :mapId AND m.roadAddress = :roadAddress AND m.isDeleted = false")
    List<String> findActiveNamesByMapIdAndRoadAddress(@Param("mapId") Long mapId, @Param("roadAddress") String roadAddress);

    // ======================== 삭제된 마커 관련 ========================

    // 사용자가 지금 주어진 권한(복구와 같은 ALL)으로 참여한 지도의 삭제된 마커 조회 (30일 내 복구 가능한 것만, #185).
    // 등록자·삭제자·역할(OWNER)과 무관하고, 복구 권한 확인(MapValidator.validateMapAuthority: 참여 정보의 authority)과 같은 조건이다.
    // 지도는 함께 읽는다(항목마다 지도 조회 방지). 참여 확인은 EXISTS라 마커가 중복되지 않는다.
    @Query("""
        SELECT m FROM Marker m
        JOIN FETCH m.map mp
        WHERE m.isDeleted = true
          AND m.deletedAt > :thirtyDaysAgo
          AND EXISTS (
              SELECT 1 FROM MapParticipation p
              WHERE p.map.id = mp.id AND p.user.id = :userId AND p.authority = :authority
          )
    """)
    List<Marker> findDeletedInMapsWithAuthorityWithinRetentionPeriod(@Param("userId") Long userId,
                                                                     @Param("authority") MapAuthority authority,
                                                                     @Param("thirtyDaysAgo") LocalDateTime thirtyDaysAgo);

    // 완전 삭제 대상 조회 (30일 경과한 소프트 삭제 마커들)
    @Query("SELECT m FROM Marker m WHERE m.isDeleted = true AND m.deletedAt < :thirtyDaysAgo")
    List<Marker> findPermanentDeletionTargets(@Param("thirtyDaysAgo") LocalDateTime thirtyDaysAgo);

    // ======================== 리뷰 관련 ========================

    // 특정 마커의 리뷰 개수 확인
    @Query("SELECT COUNT(r) FROM Review r WHERE r.marker.id = :markerId")
    long countReviewsByMarkerId(@Param("markerId") Long markerId);

    // 마커 ID 목록의 리뷰 개수를 한 번에 집계 (리뷰가 없는 마커는 결과에 없음). 빈 목록으로 호출하지 않는다
    @Query("""
        SELECT r.marker.id AS markerId,
               COUNT(r.id) AS reviewCount
        FROM Review r
        WHERE r.marker.id IN :markerIds
        GROUP BY r.marker.id
    """)
    List<MarkerReviewCount> countReviewsByMarkerIds(@Param("markerIds") List<Long> markerIds);

    // ======================== 회원 탈퇴 ========================

    // 회원 탈퇴 전 정리(#212): 그 회원이 등록한 마커(지운 마커 포함)를 지우지 않고 등록자만 비운다
    @Modifying
    @Query("UPDATE Marker m SET m.user = null WHERE m.user.id = :userId")
    int clearUserByUserId(@Param("userId") Long userId);

    // 회원 탈퇴 contents=DELETE(#227): 그 회원이 등록한 마커 중 리뷰가 하나도 없는 것을 행째 삭제(지운 마커 포함).
    // 그 회원의 리뷰를 먼저 지운 뒤 부르므로, 남은 리뷰는 다른 사람(작성자 없는 리뷰 포함) 것이다. 리뷰가 남은 마커는 clearUserByUserId로 작성자만 비운다
    @Modifying
    @Query("DELETE FROM Marker m WHERE m.user.id = :userId AND NOT EXISTS (SELECT r.id FROM Review r WHERE r.marker.id = m.id)")
    int deleteAllByUserIdWithoutReviews(@Param("userId") Long userId);

    // 내 글 개수(#227 GET /api/user/me/content-counts): 내가 등록한 마커 전부(지운 마커 포함 — /api/markers/my 길이와 다를 수 있음)
    @Query("SELECT COUNT(m) FROM Marker m WHERE m.user.id = :userId")
    long countAllByUserId(@Param("userId") Long userId);

    interface MarkerReviewCount {
        Long getMarkerId();
        Long getReviewCount();
    }
}
