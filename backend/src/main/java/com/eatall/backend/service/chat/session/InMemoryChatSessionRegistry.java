package com.eatall.backend.service.chat.session;

import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Component
public class InMemoryChatSessionRegistry implements ChatSessionRegistry {
    private final Map<String, Long> sessionUsers = new ConcurrentHashMap<>();
    private final Map<Long, Set<String>> userSessions = new ConcurrentHashMap<>();

    @Override
    public void connect(String sessionId, Long userId) {
        sessionUsers.put(sessionId, userId);
        userSessions.computeIfAbsent(userId, key -> ConcurrentHashMap.newKeySet()).add(sessionId);
    }

    @Override
    public void disconnect(String sessionId) {
        Long userId = sessionUsers.remove(sessionId);
        if (userId == null) {
            return;
        }

        Set<String> sessions = userSessions.get(userId);
        if (sessions != null) {
            sessions.remove(sessionId);
            if (sessions.isEmpty()) {
                userSessions.remove(userId);
            }
        }
    }

    @Override
    public Set<String> findSessionIds(Long userId) {
        return Collections.unmodifiableSet(userSessions.getOrDefault(userId, Set.of()));
    }
}
