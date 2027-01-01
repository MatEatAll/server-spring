package com.eatall.backend.repository;

import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MapInvitationRepository extends JpaRepository<MapInvitation, Long> {
    Optional<MapInvitation> findByIdAndReceiverId(Long mapInvitationId, Long userId);

    boolean existsByMapIdAndSenderIdAndReceiverId(Long mapId, Long senderId, Long receiverId);

    // (지도, 보낸 사람, 받는 사람)은 유일 제약이라 많아야 한 건. 재초대 때 기존 기록을 되살리려고 조회한다 (#181)
    Optional<MapInvitation> findByMapIdAndSenderIdAndReceiverId(Long mapId, Long senderId, Long receiverId);

    // 보낸 사람 → 받는 사람의 초대·참여 요청 중 주어진 지도들에 해당하는 것을 한 번에 조회 (#136)
    List<MapInvitation> findAllBySenderIdAndReceiverIdAndMapIdIn(Long senderId, Long receiverId, List<Long> mapIds);

    // 보낸 사람 → 받는 사람의 기록 중 주어진 상태인 것 (#204: 차단 때 상대가 나에게 보낸 대기 초대·참여 요청을 닫는다)
    List<MapInvitation> findAllBySenderIdAndReceiverIdAndStatus(Long senderId, Long receiverId, InvitationStatus status);

    /**
     * 사용자가 받은 초대 중 주어진 상태인 것을 지도·보낸 사람과 함께 받은 시각 최신순으로 조회 (#177)
     * 받는 사람이 이미 참여 중인(OWNER 포함) 지도의 것은 뺀다 → 소유자로서 받은 참여 요청과 이미 멤버라 수락할 수 없는 초대가 빠진다.
     * 받은 시각은 마지막 변경 시각(updatedAt, 비어 있으면 createdAt) (#223): PENDING 기록의 마지막 변경은 생성 또는
     * 거절·강퇴 뒤 다시 초대(#181 되살림)뿐이라, 처음 초대는 처음 시각·다시 초대는 다시 초대한 시각이 된다.
     */
    @Query("""
        SELECT mi
        FROM MapInvitation mi
        JOIN FETCH mi.map m
        JOIN FETCH mi.sender s
        WHERE mi.receiver.id = :userId
          AND mi.status = :status
          AND NOT EXISTS (
              SELECT mp.id FROM MapParticipation mp
              WHERE mp.map = m AND mp.user.id = :userId
          )
        ORDER BY COALESCE(mi.updatedAt, mi.createdAt) DESC, mi.id DESC
    """)
    List<MapInvitation> findReceivedInvitations(@Param("userId") Long userId,
                                                @Param("status") InvitationStatus status);

    /**
     * 지도 소유자가 받은 참여 요청 중 주어진 상태인 것을 지도·요청자와 함께 요청 시각 최신순으로 조회 (#198)
     * - 받는 사람이 그 지도의 OWNER인 기록만(= 참여 요청). 내가 받은 초대는 나오지 않는다.
     * - 요청자가 지금 그 지도에 참여 중인 것은 뺀다.
     * - 요청 시각은 updatedAt: PENDING 기록의 마지막 변경은 생성 또는 되살림뿐이다.
     */
    @Query("""
        SELECT mi
        FROM MapInvitation mi
        JOIN FETCH mi.map m
        JOIN FETCH mi.sender s
        WHERE mi.receiver.id = :userId
          AND mi.status = :status
          AND EXISTS (
              SELECT o.id FROM MapParticipation o
              WHERE o.map = m AND o.user.id = :userId AND o.role = :ownerRole
          )
          AND NOT EXISTS (
              SELECT p.id FROM MapParticipation p
              WHERE p.map = m AND p.user = s
          )
        ORDER BY mi.updatedAt DESC, mi.id DESC
    """)
    List<MapInvitation> findReceivedJoinRequests(@Param("userId") Long userId,
                                                 @Param("status") InvitationStatus status,
                                                 @Param("ownerRole") com.eatall.backend.domain.enums.MapRole ownerRole);
}
