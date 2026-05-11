package com.eatall.backend.service.chat.publisher;

import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class ChatMessagePublisher {
    private final ObjectProvider<SimpMessagingTemplate> messagingTemplateProvider;

    public void publishToRoom(Long roomId, ChatMessageResponse message) {
        messagingTemplateProvider.getObject()
                .convertAndSend("/sub/chat/room/" + roomId, message);
    }
}
