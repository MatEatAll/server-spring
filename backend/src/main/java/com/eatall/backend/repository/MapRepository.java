package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.enums.MapRole;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.eatall.backend.domain.dto.projection.MapWithParticipationDto;
import java.util.List;
import java.util.Optional;

@Repository
public interface MapRepository extends JpaRepository<Map, Long> {
    boolean existsById(Long id);

    @Query("SELECT new com.eatall.backend.domain.dto.projection.MapWithParticipationDto(m, p) FROM Map m LEFT JOIN MapParticipation p ON p.map.id = m.id AND p.user.id = :userId WHERE m.id = :mapId")
    Optional<MapWithParticipationDto> findByIdWithUserParticipation(@Param("mapId") Long mapId, @Param("userId") Long userId);

    // 사용자가 주어진 역할(OWNER 등)로 참여한 지도 목록, 최신 생성 순 (#136)
    @Query("""
        SELECT DISTINCT m
        FROM MapParticipation mp
        JOIN mp.map m
        WHERE mp.user.id = :userId
          AND mp.role = :role
        ORDER BY m.createdAt DESC, m.id DESC
    """)
    List<Map> findMapsByParticipantRoleLatestFirst(@Param("userId") Long userId, @Param("role") MapRole role);

    // 사용자가 주어진 역할(OWNER)로 참여한 지도 중 찾기를 켠 지도만, 최신 생성 순 (#221, 남의 지도 목록)
    @Query("""
        SELECT DISTINCT m
        FROM MapParticipation mp
        JOIN mp.map m
        WHERE mp.user.id = :userId
          AND mp.role = :role
          AND m.discoverable = true
        ORDER BY m.createdAt DESC, m.id DESC
    """)
    List<Map> findDiscoverableMapsByOwnerLatestFirst(@Param("userId") Long userId, @Param("role") MapRole role);

    // 지도 행을 잠그고 읽는다 (#201). 초대 링크 만들기(지도당 쓸 수 있는 링크 하나)와 링크 참여(같은 사람 중복 참여 방지)를 차례로 처리한다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT m FROM Map m WHERE m.id = :mapId")
    Optional<Map> findByIdForUpdate(@Param("mapId") Long mapId);
}
