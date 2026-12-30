package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.MapMemberBan;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MapMemberBanRepository extends JpaRepository<MapMemberBan, Long> {

    boolean existsByMapIdAndUserId(Long mapId, Long userId);

    // 소유자가 다시 받아들이면(초대·참여 요청 수락) 강퇴 기록을 지운다 (#201). 지운 행 수(0 또는 1)
    @Modifying
    @Query("DELETE FROM MapMemberBan b WHERE b.map.id = :mapId AND b.user.id = :userId")
    int deleteByMapIdAndUserId(@Param("mapId") Long mapId, @Param("userId") Long userId);
}
