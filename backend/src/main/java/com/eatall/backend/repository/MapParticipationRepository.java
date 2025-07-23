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
    List<MapParticipation> findAllByUserId(Long userId);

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
}
