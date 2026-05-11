package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.chat.ChatReadStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChatReadStatusRepository extends JpaRepository<ChatReadStatus, Long> {
    Optional<ChatReadStatus> findByRoomIdAndUserId(Long roomId, Long userId);
}
