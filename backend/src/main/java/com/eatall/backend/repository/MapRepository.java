package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Map;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.eatall.backend.domain.dto.projection.MapWithParticipationDto;
import java.util.Optional;

@Repository
public interface MapRepository extends JpaRepository<Map, Long> {
    boolean existsById(Long id);

    @Query("SELECT new com.eatall.backend.domain.dto.projection.MapWithParticipationDto(m, p) FROM Map m LEFT JOIN MapParticipation p ON p.map.id = m.id AND p.user.id = :userId WHERE m.id = :mapId")
    Optional<MapWithParticipationDto> findByIdWithUserParticipation(@Param("mapId") Long mapId, @Param("userId") Long userId);
}
