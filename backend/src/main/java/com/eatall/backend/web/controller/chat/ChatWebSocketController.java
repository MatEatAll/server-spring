package com.eatall.backend.web.controller.chat;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.WebSocketExceptionHandler;
import com.eatall.backend.service.chat.ChatService;
import com.eatall.backend.web.dto.chatdto.ChatMessageRequest;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import java.security.Principal;

@Controller
@RequiredArgsConstructor
public class ChatWebSocketController {
    private final ChatService chatService;

    @MessageMapping("/chat/message")
    public ChatMessageResponse message(@Valid @Payload ChatMessageRequest request, Principal principal) {
        if (principal == null) {
            throw new WebSocketExceptionHandler(ErrorStatus.WEBSOCKET_AUTHENTICATION_REQUIRED);
        }
        try {
            return chatService.handleMessage(Long.parseLong(principal.getName()), request);
        } catch (NumberFormatException e) {
            throw new WebSocketExceptionHandler(ErrorStatus.WEBSOCKET_AUTHENTICATION_REQUIRED);
        }
    }
}
