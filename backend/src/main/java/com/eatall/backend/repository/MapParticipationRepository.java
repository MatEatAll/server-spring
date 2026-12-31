package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.mapping.MapParticipation;
import io.lettuce.core.dynamic.annotation.Param;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MapParticipationRepository extends JpaRepository<MapParticipation, Long> {
    Optional<MapParticipation> findByMapIdAndUserId(Long mapId, Long userId);
    List<MapParticipation> findAllByMapId(Long mapId);

    // 지도 참여자와 사용자를 함께 조회. @Async 알림처럼 영속성 컨텍스트 밖에서 사용자 필드를 읽는 곳에서 쓴다 (#177)
    @Query("SELECT mp FROM MapParticipation mp JOIN FETCH mp.user WHERE mp.map.id = :mapId")
    List<MapParticipation> findAllWithUserByMapId(@org.springframework.data.repository.query.Param("mapId") Long mapId);

    // 지도 멤버 중 blockedUserId를 차단한 사람의 id (#204). 그 사람의 마커·리뷰 알림을 이 멤버들에게 보내지 않는다
    @Query("""
            SELECT mp.user.id FROM MapParticipation mp
            WHERE mp.map.id = :mapId
              AND EXISTS (SELECT b.id FROM UserBlock b WHERE b.blocker = mp.user AND b.blocked.id = :blockedUserId)
            """)
    List<Long> findUserIdsBlockingInMap(@org.springframework.data.repository.query.Param("mapId") Long mapId,
                                        @org.springframework.data.repository.query.Param("blockedUserId") Long blockedUserId);
    List<MapParticipation> findAllByUserId(Long userId);

    // 사용자의 참여 행을 지도와 함께 한 번에 조회 (#197). 내 지도 목록에서 지도마다 지도 행을 다시 읽지 않게(N+1 방지)
    @Query("SELECT mp FROM MapParticipation mp JOIN FETCH mp.map WHERE mp.user.id = :userId")
    List<MapParticipation> findAllWithMapByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    // 여러 지도의 특정 역할(예: OWNER) 참여 행을 사용자와 함께 한 번에 조회 (#182, 지도 수만큼 쿼리가 늘지 않게)
    @Query("SELECT mp FROM MapParticipation mp JOIN FETCH mp.user WHERE mp.map.id IN :mapIds AND mp.role = :role ORDER BY mp.id")
    List<MapParticipation> findAllWithUserByMapIdInAndRole(
            @org.springframework.data.repository.query.Param("mapIds") List<Long> mapIds,
            @org.springframework.data.repository.query.Param("role") MapRole role);

    // 사용자가 주어진 지도들 중 어디에 참여 중인지 한 번에 조회 (#136)
    List<MapParticipation> findAllByUserIdAndMapIdIn(Long userId, List<Long> mapIds);

    boolean existsByMapIdAndUserId(Long mapId, Long userId);

    Optional<MapParticipation> findByMapId(Long mapId);

    Optional<MapParticipation> findByMapIdAndRole(Long mapId, MapRole role);

    @Query("""
    SELECT DISTINCT u
    FROM MapParticipation mp
    JOIN mp.user u
    WHERE u.nickname = :nickname
    """)
    Optional<List<User>> findDistinctUsersByNickname(@Param("nickname") String nickname);

    //지도 ID 목록에 대해 마커 수 & 참여자 수를 한 번에 집계
    @Query("""
        SELECT mp.map.id AS mapId,
               COUNT(DISTINCT m.id) AS markerCount,
               COUNT(DISTINCT mp.id) AS participantCount
        FROM MapParticipation mp
        LEFT JOIN Marker m
               ON m.map.id = mp.map.id
              AND m.isDeleted = false
        WHERE mp.map.id IN :mapIds
        GROUP BY mp.map.id
    """)
    List<MapStats> countMapStatsByMapIds(@Param("mapIds") List<Long> mapIds);

    // 나 혼자 쓰는 지도(#227): 그 지도의 참여 행이 나 하나뿐인 지도 id(역할 무관). 회원 탈퇴 때 KEEP·DELETE 모두 지운다
    @Query("""
        SELECT mp.map.id FROM MapParticipation mp
        WHERE mp.user.id = :userId
          AND (SELECT COUNT(p2.id) FROM MapParticipation p2 WHERE p2.map.id = mp.map.id) = 1
    """)
    List<Long> findSoloMapIdsByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    // 나 혼자 쓰는 지도 수(#227 GET /api/user/me/content-counts). 기준은 findSoloMapIdsByUserId와 같다
    @Query("""
        SELECT COUNT(mp.id) FROM MapParticipation mp
        WHERE mp.user.id = :userId
          AND (SELECT COUNT(p2.id) FROM MapParticipation p2 WHERE p2.map.id = mp.map.id) = 1
    """)
    long countSoloMapsByUserId(@org.springframework.data.repository.query.Param("userId") Long userId);

    interface MapStats {
        Long getMapId();
        Long getMarkerCount();
        Long getParticipantCount();
    }
}
