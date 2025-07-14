package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.MapParticipation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MapParticipationRepository extends JpaRepository<MapParticipation, Long> {
    // 해당 지도에 참여한 참여 정보를 반환
    Optional<MapParticipation> findByUserIdAndMapId(Long userId, Long mapId);

}
