package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByRoomIdOrderByCreatedAtDesc(Long roomId, Pageable pageable);

    /**
     * 회원 탈퇴 전 정리(#212): 그 회원이 고객인 문의 방의 메시지 전부(관리자 답장 포함)를 지운다.
     */
    @Modifying
    @Query("DELETE FROM ChatMessage m WHERE m.room.id IN (SELECT r.id FROM ChatRoom r WHERE r.customer.id = :userId)")
    int deleteAllInRoomsOfCustomer(@Param("userId") Long userId);

    /**
     * 회원 탈퇴 전 정리(#212): 다른 사람의 방에 그 회원이 보낸 메시지(관리자 계정의 답장)는 남기고 보낸 사람만 비운다.
     * 고객 방 메시지를 먼저 지운 뒤 부른다.
     */
    @Modifying
    @Query("UPDATE ChatMessage m SET m.sender = null WHERE m.sender.id = :userId")
    int clearSenderByUserId(@Param("userId") Long userId);
}
