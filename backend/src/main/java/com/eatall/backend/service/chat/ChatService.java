package com.eatall.backend.service.chat;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.ChatExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.chat.*;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.ChatMessageRepository;
import com.eatall.backend.repository.ChatReadStatusRepository;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.chat.publisher.ChatMessagePublisher;
import com.eatall.backend.web.dto.chatdto.ChatMessageRequest;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import com.eatall.backend.web.dto.chatdto.ChatRoomResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional
public class ChatService {
    private final ChatMessageRepository chatMessageRepository;
    private final ChatReadStatusRepository chatReadStatusRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final UserRepository userRepository;
    private final ChatMessagePublisher chatMessagePublisher;

    public ChatRoomResponse createRoom() {
        Long currentUserId = AuthenticationUtil.getAuthenticatedUserId();

        return chatRoomRepository.findByCustomerIdAndClosedFalse(currentUserId)
                .map(ChatRoomResponse::from)
                .orElseGet(() -> {
                    User customer = getUser(currentUserId);

                    ChatRoom room = ChatRoom.builder()
                            .customer(customer)
                            .title(resolveTitle(customer))
                            .build();

                    return ChatRoomResponse.from(chatRoomRepository.save(room));
                });
    }

    @Transactional(readOnly = true)
    public Page<ChatRoomResponse> findRoomsForCurrentUser(Pageable pageable) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        User user = getUser(userId);

        Page<ChatRoom> rooms = isAdmin(user)
                ? chatRoomRepository.findAllByOrderByUpdatedAtDesc(pageable)
                : chatRoomRepository.findAllByCustomerIdOrderByUpdatedAtDesc(userId, pageable);

        return rooms.map(ChatRoomResponse::from);
    }

    public ChatMessageResponse handleMessage(Long senderId, ChatMessageRequest request) {
        ChatRoom room = getRoom(request.getRoomId());
        ChatMessageType type = request.getType() == null ? ChatMessageType.MESSAGE : request.getType();

        return switch (type) {
            case MESSAGE -> sendMessage(room, senderId, request.getContent());
            case SYSTEM -> sendSystemMessage(room, request.getContent());
            case READ -> markAsRead(room, senderId, request.getLastReadMessageId());
            case CLOSE -> closeRoom(room, senderId, request.getContent());
        };
    }

    public ChatMessageResponse sendSystemMessage(Long roomId, String content) {
        return sendSystemMessage(getRoom(roomId), content);
    }

    public ChatMessageResponse closeRoom(Long roomId, Long senderId) {
        return closeRoom(getRoom(roomId), senderId, null);
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> findRecentMessages(Long roomId, int size, Long userId) {
        ChatRoom room = getRoom(roomId);
        validateAccess(room, userId);

        int limit = Math.max(1, Math.min(size, 100));

        List<ChatMessageResponse> messages = new java.util.ArrayList<>(chatMessageRepository
                .findByRoomIdOrderByCreatedAtDesc(roomId, PageRequest.of(0, limit))
                .stream()
                .map(ChatMessageResponse::from)
                .toList());

        Collections.reverse(messages);

        return messages;
    }

    @Transactional(readOnly = true)
    public ChatRoom getRoom(Long roomId) {
        return chatRoomRepository.findById(roomId)
                .orElseThrow(() -> new ChatExceptionHandler(ErrorStatus.CHAT_ROOM_NOT_FOUND));
    }

    public void validateAccess(Long roomId, Long userId) {
        validateAccess(getRoom(roomId), userId);
    }

    private void validateAccess(ChatRoom room, Long userId) {
        User user = getUser(userId);
        validateAccess(room, user);
    }

    private void validateAccess(ChatRoom room, User user) {
        if (isAdmin(user)) return;

        if (!room.canAccess(user)) {
            throw new ChatExceptionHandler(ErrorStatus.CHAT_ACCESS_DENIED);
        }
    }

    private ChatMessageResponse sendMessage(ChatRoom room, Long senderId, String content) {
        validateRoomOpen(room);
        User sender = getUser(senderId);
        validateAccess(room, sender);
        if (!StringUtils.hasText(content)) {
            throw new ChatExceptionHandler(ErrorStatus.CHAT_MESSAGE_EMPTY);
        }

        ChatMessage message = saveChatMessage(
                room,
                ChatMessageType.MESSAGE,
                room.resolveSenderType(sender),
                sender,
                content
        );

        return publish(room.getId(), ChatMessageResponse.from(message));
    }

    private ChatMessageResponse sendSystemMessage(ChatRoom room, String content) {
        ChatMessage message = saveChatMessage(
                room,
                ChatMessageType.SYSTEM,
                SenderType.SYSTEM,
                null,
                StringUtils.hasText(content) ? content : "시스템 알림입니다."
        );

        return publish(room.getId(), ChatMessageResponse.from(message));
    }

    private ChatMessageResponse markAsRead(ChatRoom room, Long senderId, Long lastReadMessageId) {
        User sender = getUser(senderId);
        validateAccess(room, sender);

        ChatReadStatus readStatus = chatReadStatusRepository.findByRoomIdAndUserId(room.getId(), senderId)
                .orElseGet(() -> ChatReadStatus.builder()
                        .room(room)
                        .user(sender)
                        .build());
        readStatus.updateLastReadMessageId(lastReadMessageId);
        chatReadStatusRepository.save(readStatus);

        return publish(
                room.getId(),
                ChatMessageResponse.readEvent(room.getId(), senderId, room.resolveSenderType(sender), lastReadMessageId)
        );
    }

    private ChatMessageResponse closeRoom(ChatRoom room, Long senderId, String content) {
        User sender = getUser(senderId);
        validateAccess(room, sender);
        validateAdmin(sender);
        if (!room.isClosed()) {
            room.close();
        }

        ChatMessage message = saveChatMessage(
                room,
                ChatMessageType.CLOSE,
                room.resolveSenderType(sender),
                sender,
                StringUtils.hasText(content) ? content : "상담이 종료되었습니다."
        );

        return publish(room.getId(), ChatMessageResponse.from(message));
    }

    private ChatMessage saveChatMessage(
            ChatRoom room,
            ChatMessageType type,
            SenderType senderType,
            User sender,
            String content
    ) {
        return chatMessageRepository.save(ChatMessage.builder()
                .room(room)
                .type(type)
                .senderType(senderType)
                .sender(sender)
                .content(content)
                .build());
    }

    private ChatMessageResponse publish(Long roomId, ChatMessageResponse response) {
        chatMessagePublisher.publishToRoom(roomId, response);
        return response;
    }

    private void validateRoomOpen(ChatRoom room) {
        if (room.isClosed()) {
            throw new ChatExceptionHandler(ErrorStatus.CHAT_ROOM_CLOSED);
        }
    }

    private User getUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ChatExceptionHandler(ErrorStatus.CHAT_USER_NOT_FOUND));
    }

    private String resolveTitle(User customer) {
        return customer.getNickname() + "님의 1:1 문의";
    }

    private boolean isAdmin(User user) {
        return RoleType.ROLE_ADMIN.equals(user.getRoleName());
    }

    private void validateAdmin(User user) {
        if (!isAdmin(user)) {
            throw new ChatExceptionHandler(ErrorStatus.CHAT_ACCESS_DENIED);
        }
    }
}
