package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatRoom;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {
    Page<ChatRoom> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    Page<ChatRoom> findAllByCustomerIdOrderByUpdatedAtDesc(Long userId, Pageable pageable);

    Optional<ChatRoom> findByCustomerIdAndClosedFalse(Long customerId);
}
