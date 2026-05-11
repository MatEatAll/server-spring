package com.eatall.backend.config.webSocket;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.WebSocketExceptionHandler;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.chat.ChatService;
import com.eatall.backend.service.chat.session.ChatSessionRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;

@Component
@RequiredArgsConstructor
public class WebSocketAuthChannelInterceptor implements ChannelInterceptor {
    private final JwtTokenProvider jwtTokenProvider;
    private final ChatSessionRegistry chatSessionRegistry;
    private final ChatService chatService;

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = StompHeaderAccessor.wrap(message);

        if (StompCommand.CONNECT.equals(accessor.getCommand())) {
            String token = resolveToken(accessor);
            if (!StringUtils.hasText(token) || !jwtTokenProvider.validateToken(token)) {
                throw new WebSocketExceptionHandler(ErrorStatus.WEBSOCKET_UNAUTHORIZED);
            }

            Authentication authentication = jwtTokenProvider.getAuthentication(token);
            accessor.setUser(authentication);
            Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
            if (sessionAttributes != null) {
                sessionAttributes.put("authentication", authentication);
            }
            if (accessor.getSessionId() != null) {
                chatSessionRegistry.connect(accessor.getSessionId(), resolveUserId(authentication));
            }
        } else {
            Authentication authentication = resolveAuthentication(accessor);
            if (authentication != null) {
                accessor.setUser(authentication);
                if (StompCommand.SUBSCRIBE.equals(accessor.getCommand())) {
                    validateSubscribe(accessor, authentication);
                }
            }
        }

        return MessageBuilder.createMessage(message.getPayload(), accessor.getMessageHeaders());
    }

    private String resolveToken(StompHeaderAccessor accessor) {
        String bearerToken = accessor.getFirstNativeHeader("Authorization");
        if (!StringUtils.hasText(bearerToken)) {
            bearerToken = accessor.getFirstNativeHeader("authorization");
        }
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer ")) {
            return bearerToken.substring(7).trim();
        }
        return null;
    }

    private Authentication resolveAuthentication(StompHeaderAccessor accessor) {
        if (accessor.getUser() instanceof Authentication authentication) {
            return authentication;
        }

        Map<String, Object> sessionAttributes = accessor.getSessionAttributes();
        if (sessionAttributes == null) {
            return null;
        }

        Object authentication = sessionAttributes.get("authentication");
        return authentication instanceof Authentication auth ? auth : null;
    }

    private void validateSubscribe(StompHeaderAccessor accessor, Authentication authentication) {
        Long roomId = resolveRoomId(accessor.getDestination());
        if (roomId == null) {
            return;
        }
        chatService.validateAccess(roomId, resolveUserId(authentication));
    }

    private Long resolveRoomId(String destination) {
        String prefix = "/sub/chat/room/";
        if (!StringUtils.hasText(destination) || !destination.startsWith(prefix)) {
            return null;
        }
        try {
            return Long.parseLong(destination.substring(prefix.length()));
        } catch (NumberFormatException e) {
            throw new WebSocketExceptionHandler(ErrorStatus.WEBSOCKET_INVALID_DESTINATION);
        }
    }

    private Long resolveUserId(Authentication authentication) {
        try {
            return Long.parseLong(authentication.getName());
        } catch (NumberFormatException e) {
            throw new WebSocketExceptionHandler(ErrorStatus.WEBSOCKET_AUTHENTICATION_REQUIRED);
        }
    }
}
