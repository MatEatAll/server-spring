package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatReadStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ChatReadStatusRepository extends JpaRepository<ChatReadStatus, Long> {
    Optional<ChatReadStatus> findByRoomIdAndUserId(Long roomId, Long userId);

    /**
     * 회원 탈퇴 전 정리(#212): 그 회원이 고객인 문의 방의 읽음 표시 전부(관리자 것 포함)와,
     * 다른 방에 그 회원이 남긴 읽음 표시를 지운다.
     */
    @Modifying
    @Query("DELETE FROM ChatReadStatus s WHERE s.user.id = :userId "
            + "OR s.room.id IN (SELECT r.id FROM ChatRoom r WHERE r.customer.id = :userId)")
    int deleteAllForWithdrawnUser(@Param("userId") Long userId);
}
