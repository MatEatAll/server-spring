package com.eatall.backend.web.dto.chatdto;

import com.eatall.backend.domain.entity.chat.ChatRoom;
import lombok.Builder;

import java.time.LocalDateTime;

@Builder
public record ChatRoomResponse(
        Long roomId,
        Long customerId,
        String customerNickname,
        String title,
        boolean closed,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static ChatRoomResponse from(ChatRoom room) {
        return ChatRoomResponse.builder()
                .roomId(room.getId())
                .customerId(room.getCustomer().getId())
                .customerNickname(room.getCustomer().getNickname())
                .title(room.getTitle())
                .closed(room.isClosed())
                .createdAt(room.getCreatedAt())
                .updatedAt(room.getUpdatedAt())
                .build();
    }
}
