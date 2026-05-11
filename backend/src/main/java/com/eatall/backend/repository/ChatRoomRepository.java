package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatRoom;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {
    List<ChatRoom> findAllByCustomerIdOrderByUpdatedAtDesc(Long customerId);

    List<ChatRoom> findAllByOrderByUpdatedAtDesc();

    Optional<ChatRoom> findByCustomerIdAndClosedFalse(Long customerId);
}
