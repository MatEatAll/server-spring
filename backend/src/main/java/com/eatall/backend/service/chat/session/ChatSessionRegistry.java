package com.eatall.backend.service.chat.session;

import java.util.Set;

public interface ChatSessionRegistry {
    void connect(String sessionId, Long userId);

    void disconnect(String sessionId);

    Set<String> findSessionIds(Long userId);
}
