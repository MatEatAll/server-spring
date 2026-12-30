package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.MapInviteLink;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MapInviteLinkRepository extends JpaRepository<MapInviteLink, Long> {

    // token은 유일 제약이라 많아야 한 건 (#201)
    Optional<MapInviteLink> findByToken(String token);

    boolean existsByToken(String token);

    // 지도의 쓸 수 있는 링크(꺼지지 않았고 만료 전). 정상이면 0~1건, 최신이 앞 (#201)
    @Query("""
        SELECT l
        FROM MapInviteLink l
        WHERE l.map.id = :mapId
          AND l.disabledAt IS NULL
          AND l.expiresAt > :now
        ORDER BY l.id DESC
    """)
    List<MapInviteLink> findActiveByMapId(@Param("mapId") Long mapId, @Param("now") LocalDateTime now);
}
