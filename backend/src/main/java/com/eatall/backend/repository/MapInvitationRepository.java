package com.eatall.backend.repository;

import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface MapInvitationRepository extends JpaRepository<MapInvitation, Long> {
    Optional<MapInvitation> findByIdAndReceiverId(Long mapInvitationId, Long userId);

    boolean existsByMapIdAndSenderIdAndReceiverId(Long mapId, Long senderId, Long receiverId);

    // 보낸 사람 → 받는 사람의 초대·참여 요청 중 주어진 지도들에 해당하는 것을 한 번에 조회 (#136)
    List<MapInvitation> findAllBySenderIdAndReceiverIdAndMapIdIn(Long senderId, Long receiverId, List<Long> mapIds);
}
