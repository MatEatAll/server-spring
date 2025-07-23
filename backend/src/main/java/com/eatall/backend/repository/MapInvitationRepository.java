package com.eatall.backend.repository;

import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface MapInvitationRepository extends JpaRepository<MapInvitation, Long> {
    Optional<MapInvitation> findByIdAndReceiverId(Long mapInvitationId, Long userId);

    boolean existsByMapIdAndSenderIdAndReceiverId(Long mapId, Long senderId, Long receiverId);
}