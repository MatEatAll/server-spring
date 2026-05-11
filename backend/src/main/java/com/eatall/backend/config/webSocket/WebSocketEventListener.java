package com.eatall.backend.config.webSocket;

import com.eatall.backend.service.chat.session.ChatSessionRegistry;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

@Component
@RequiredArgsConstructor
public class WebSocketEventListener {
    private final ChatSessionRegistry chatSessionRegistry;

    @EventListener
    public void handleDisconnect(SessionDisconnectEvent event) {
        chatSessionRegistry.disconnect(event.getSessionId());
    }
}
