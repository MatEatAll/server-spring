package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.enums.FoodType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MarkerRepository extends JpaRepository<Marker, Long> {

    // 특정 지도의 모든 마커 조회
    List<Marker> findByMapId(Long mapId);

    // 특정 지도의 특정 사용자 마커 조회
    List<Marker> findByMapIdAndUserId(Long mapId, Long userId);

    // 특정 사용자의 모든 마커 조회
    List<Marker> findByUserId(Long userId);

    // 마커 ID와 사용자 ID로 마커 조회 (권한 체크용)
    Optional<Marker> findByIdAndUserId(Long markerId, Long userId);

    // 특정 지도에서 음식 카테고리별 마커 조회
    @Query("SELECT m FROM Marker m WHERE m.map.id = :mapId AND m.foodCategory = :foodCategory")
    List<Marker> findByMapIdAndFoodCategory(@Param("mapId") Long mapId,
                                            @Param("foodCategory") FoodType foodCategory);
    // 특정 지도의 마커 개수 조회
    long countByMapId(Long mapId);

    // 특정 지도에서 마커 존재 여부 확인
    boolean existsByMapIdAndId(Long mapId, Long markerId);

    boolean existsByMapIdAndRoadAddress(Long mapId, String roadAddress);
}
