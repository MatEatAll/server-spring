package com.eatall.backend.web.dto.chatdto;

import com.eatall.backend.domain.entity.chat.ChatMessage;
import com.eatall.backend.domain.entity.chat.ChatMessageType;
import com.eatall.backend.domain.entity.chat.SenderType;
import lombok.Builder;

import java.time.LocalDateTime;

@Builder
public record ChatMessageResponse(
        Long messageId,
        Long roomId,
        ChatMessageType type,
        SenderType senderType,
        Long senderId,
        String senderNickname,
        String content,
        Long lastReadMessageId,
        LocalDateTime createdAt
) {
    public static ChatMessageResponse from(ChatMessage message) {
        return ChatMessageResponse.builder()
                .messageId(message.getId())
                .roomId(message.getRoom().getId())
                .type(message.getType())
                .senderType(message.getSenderType())
                .senderId(message.getSender() == null ? null : message.getSender().getId())
                .senderNickname(message.getSender() == null ? "SYSTEM" : message.getSender().getNickname())
                .content(message.getContent())
                .createdAt(message.getCreatedAt())
                .build();
    }

    public static ChatMessageResponse readEvent(Long roomId, Long senderId, SenderType senderType, Long lastReadMessageId) {
        return ChatMessageResponse.builder()
                .roomId(roomId)
                .type(ChatMessageType.READ)
                .senderType(senderType)
                .senderId(senderId)
                .lastReadMessageId(lastReadMessageId)
                .build();
    }
}
