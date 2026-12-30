package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {
    Page<ChatRoom> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    Page<ChatRoom> findAllByCustomerIdOrderByUpdatedAtDesc(Long userId, Pageable pageable);

    Optional<ChatRoom> findByCustomerIdAndClosedFalse(Long customerId);

    /**
     * 회원 탈퇴 전 정리(#212): 그 회원이 고객인 문의 방을 지운다. 방의 읽음 표시·메시지를 먼저 지운 뒤 부른다.
     */
    @Modifying
    @Query("DELETE FROM ChatRoom r WHERE r.customer.id = :userId")
    int deleteAllByCustomerIdForWithdrawal(@Param("userId") Long userId);
}
