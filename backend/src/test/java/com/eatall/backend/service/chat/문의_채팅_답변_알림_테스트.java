package com.eatall.backend.service.chat;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.chat.ChatMessage;
import com.eatall.backend.domain.entity.chat.ChatMessageType;
import com.eatall.backend.domain.entity.chat.ChatRoom;
import com.eatall.backend.domain.entity.chat.SenderType;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.ChatMessageRepository;
import com.eatall.backend.repository.ChatReadStatusRepository;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.FcmService;
import com.eatall.backend.service.chat.publisher.ChatMessagePublisher;
import com.eatall.backend.web.dto.chatdto.ChatMessageRequest;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #202 문의 채팅: 관리자가 답하면 그 방의 사용자에게 푸시를 보낸다.
 * 사용자 메시지·시스템 메시지·상담 종료·읽음에는 보내지 않고, 푸시 실패가 저장·실시간 전송을 막지 않는다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("문의 채팅 관리자 답변 푸시 (#202)")
class 문의_채팅_답변_알림_테스트 {

    private static final long ROOM_ID = 100L;
    private static final long CUSTOMER_ID = 1L;
    private static final long ADMIN_ID = 2L;
    private static final long MESSAGE_ID = 555L;

    @InjectMocks
    private ChatService chatService;

    @Mock
    private ChatMessageRepository chatMessageRepository;
    @Mock
    private ChatReadStatusRepository chatReadStatusRepository;
    @Mock
    private ChatRoomRepository chatRoomRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ChatMessagePublisher chatMessagePublisher;
    @Mock
    private FcmService fcmService;

    @Test
    @DisplayName("관리자가 보낸 MESSAGE는 저장·발행 뒤 그 방의 사용자에게 CHAT_MESSAGE_RECEIVED 푸시를 보낸다 (data에 roomId·messageId)")
    void 관리자_답변_푸시() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        User admin = user(ADMIN_ID, "admin", RoleType.ROLE_ADMIN);
        ChatRoom room = room(customer);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room));
        given(userRepository.findById(ADMIN_ID)).willReturn(Optional.of(admin));
        givenSaveAssignsId();

        ChatMessageResponse response = chatService.handleMessage(ADMIN_ID, message("답변드립니다"));

        assertThat(response.senderType()).isEqualTo(SenderType.ADMIN);
        assertThat(response.messageId()).isEqualTo(MESSAGE_ID);
        verify(chatMessagePublisher).publishToRoom(ROOM_ID, response);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> extra = ArgumentCaptor.forClass(Map.class);
        verify(fcmService).sendToUser(
                eq(NotificationType.CHAT_MESSAGE_RECEIVED),
                eq(customer),
                eq("admin"),
                eq("user님의 1:1 문의"),
                eq(MESSAGE_ID),
                extra.capture());
        assertThat(extra.getValue())
                .containsEntry("roomId", String.valueOf(ROOM_ID))
                .containsEntry("messageId", String.valueOf(MESSAGE_ID))
                .containsEntry("senderNickname", "admin");
        // 메시지 본문은 푸시 data에 넣지 않는다
        assertThat(extra.getValue().values()).doesNotContain("답변드립니다");
    }

    @Test
    @DisplayName("사용자가 보낸 MESSAGE로는 푸시를 보내지 않는다")
    void 사용자_메시지_푸시_없음() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(customer)));
        given(userRepository.findById(CUSTOMER_ID)).willReturn(Optional.of(customer));
        givenSaveAssignsId();

        ChatMessageResponse response = chatService.handleMessage(CUSTOMER_ID, message("문의합니다"));

        verify(chatMessagePublisher).publishToRoom(ROOM_ID, response);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("SYSTEM 메시지로는 푸시를 보내지 않는다")
    void 시스템_메시지_푸시_없음() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(customer)));
        givenSaveAssignsId();

        ChatMessageRequest request = ChatMessageRequest.builder()
                .roomId(ROOM_ID)
                .type(ChatMessageType.SYSTEM)
                .content("안내")
                .build();
        chatService.handleMessage(ADMIN_ID, request);
        chatService.sendSystemMessage(ROOM_ID, "안내");

        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("상담 종료(CLOSE)로는 푸시를 보내지 않는다 (WS·REST 모두)")
    void 상담_종료_푸시_없음() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        User admin = user(ADMIN_ID, "admin", RoleType.ROLE_ADMIN);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(customer)));
        given(userRepository.findById(ADMIN_ID)).willReturn(Optional.of(admin));
        givenSaveAssignsId();

        chatService.handleMessage(ADMIN_ID, ChatMessageRequest.builder()
                .roomId(ROOM_ID)
                .type(ChatMessageType.CLOSE)
                .build());
        chatService.closeRoom(ROOM_ID, ADMIN_ID);

        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("관리자의 READ로는 푸시를 보내지 않는다")
    void 관리자_읽음_푸시_없음() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        User admin = user(ADMIN_ID, "admin", RoleType.ROLE_ADMIN);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(customer)));
        given(userRepository.findById(ADMIN_ID)).willReturn(Optional.of(admin));
        given(chatReadStatusRepository.findByRoomIdAndUserId(ROOM_ID, ADMIN_ID)).willReturn(Optional.empty());

        chatService.handleMessage(ADMIN_ID, ChatMessageRequest.builder()
                .roomId(ROOM_ID)
                .type(ChatMessageType.READ)
                .lastReadMessageId(10L)
                .build());

        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("관리자 계정이 연 방(사용자도 관리자)에서는 푸시를 보내지 않는다")
    void 관리자_본인_방_푸시_없음() {
        User admin = user(ADMIN_ID, "admin", RoleType.ROLE_ADMIN);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(admin)));
        given(userRepository.findById(ADMIN_ID)).willReturn(Optional.of(admin));
        givenSaveAssignsId();

        chatService.handleMessage(ADMIN_ID, message("테스트"));

        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("푸시 호출이 예외를 던져도 메시지 저장·실시간 전송·응답은 그대로다")
    void 푸시_실패_격리() {
        User customer = user(CUSTOMER_ID, "user", RoleType.ROLE_USER);
        User admin = user(ADMIN_ID, "admin", RoleType.ROLE_ADMIN);
        given(chatRoomRepository.findById(ROOM_ID)).willReturn(Optional.of(room(customer)));
        given(userRepository.findById(ADMIN_ID)).willReturn(Optional.of(admin));
        givenSaveAssignsId();
        willThrow(new RuntimeException("push failed"))
                .given(fcmService).sendToUser(any(), any(), any(), any(), any(), any());

        ChatMessageResponse response = chatService.handleMessage(ADMIN_ID, message("답변드립니다"));

        assertThat(response.type()).isEqualTo(ChatMessageType.MESSAGE);
        assertThat(response.content()).isEqualTo("답변드립니다");
        verify(chatMessageRepository).save(any(ChatMessage.class));
        verify(chatMessagePublisher).publishToRoom(ROOM_ID, response);
    }

    private void givenSaveAssignsId() {
        given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(invocation -> {
            ChatMessage saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", MESSAGE_ID);
            return saved;
        });
    }

    private static ChatMessageRequest message(String content) {
        return ChatMessageRequest.builder()
                .roomId(ROOM_ID)
                .type(ChatMessageType.MESSAGE)
                .content(content)
                .build();
    }

    private static ChatRoom room(User customer) {
        return ChatRoom.builder()
                .id(ROOM_ID)
                .customer(customer)
                .title(customer.getNickname() + "님의 1:1 문의")
                .build();
    }

    private static User user(Long id, String nickname, RoleType roleType) {
        return User.builder()
                .id(id)
                .nickname(nickname)
                .email(nickname + "@test.com")
                .roleName(roleType)
                .build();
    }
}
