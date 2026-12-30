package com.eatall.backend.service.chat;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.chat.ChatMessageType;
import com.eatall.backend.domain.entity.chat.ChatRoom;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.FcmService;
import com.eatall.backend.web.dto.chatdto.ChatMessageRequest;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #202 실제 DB(H2)·실제 ChatService로 관리자 답변 푸시 요청을 확인한다.
 * - 클래스·메서드에 @Transactional을 붙이지 않는다(붙이면 테스트 스레드에 세션이 열려 프록시 초기화 여부를 볼 수 없음).
 * - FcmService는 목으로 바꿔, @Async로 넘어가는 받는 사람(User)이 세션 밖에서도 읽을 수 있게 초기화됐는지 본다.
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@DisplayName("문의 채팅 관리자 답변 푸시 통합 (#202)")
class 문의_채팅_답변_알림_통합_테스트 {

    @Autowired
    private ChatService chatService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ChatRoomRepository chatRoomRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private FcmService fcmService;

    private User customer;
    private User admin;
    private ChatRoom room;

    @BeforeEach
    void setUp() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        customer = userRepository.save(User.builder()
                .nickname("chat-user-" + suffix)
                .email("chat-user-" + suffix + "@test.com")
                .roleName(RoleType.ROLE_USER)
                .fcmToken("token-chat-" + suffix)
                .isNotificationEnabled(true)
                .build());
        admin = userRepository.save(User.builder()
                .nickname("chat-admin-" + suffix)
                .email("chat-admin-" + suffix + "@test.com")
                .roleName(RoleType.ROLE_ADMIN)
                .build());
        room = chatRoomRepository.save(ChatRoom.builder()
                .customer(customer)
                .title(customer.getNickname() + "님의 1:1 문의")
                .build());
    }

    @AfterEach
    void tearDown() {
        jdbcTemplate.update("DELETE FROM chat_read_statuses WHERE room_id = ?", room.getId());
        jdbcTemplate.update("DELETE FROM chat_messages WHERE room_id = ?", room.getId());
        jdbcTemplate.update("DELETE FROM chat_rooms WHERE id = ?", room.getId());
        jdbcTemplate.update("DELETE FROM users WHERE id IN (?, ?)", customer.getId(), admin.getId());
    }

    @Test
    @DisplayName("관리자 답변: 메시지가 저장되고, 세션 밖에서도 읽을 수 있게 초기화된 사용자에게 푸시를 요청한다")
    void 관리자_답변_푸시_요청_받는_사람_초기화() {
        ChatMessageResponse response = chatService.handleMessage(admin.getId(), message());

        assertThat(response.messageId()).isNotNull();
        assertThat(countMessages()).isEqualTo(1);

        ArgumentCaptor<User> receiver = ArgumentCaptor.forClass(User.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> extra = ArgumentCaptor.forClass(Map.class);
        verify(fcmService).sendToUser(
                eq(NotificationType.CHAT_MESSAGE_RECEIVED),
                receiver.capture(),
                eq(admin.getNickname()),
                eq(room.getTitle()),
                eq(response.messageId()),
                extra.capture());

        User captured = receiver.getValue();
        assertThat(Hibernate.isInitialized(captured)).isTrue();
        // 세션이 닫힌 뒤(@Async 스레드와 같은 조건)에도 FcmService가 읽는 값을 예외 없이 읽는다
        assertThat(captured.getId()).isEqualTo(customer.getId());
        assertThat(captured.getIsNotificationEnabled()).isTrue();
        assertThat(captured.getFcmToken()).isEqualTo(customer.getFcmToken());

        assertThat(extra.getValue())
                .containsEntry("roomId", String.valueOf(room.getId()))
                .containsEntry("messageId", String.valueOf(response.messageId()))
                .containsEntry("senderNickname", admin.getNickname());
    }

    @Test
    @DisplayName("사용자 메시지: 저장되고 푸시는 요청하지 않는다")
    void 사용자_메시지_푸시_요청_없음() {
        chatService.handleMessage(customer.getId(), message());

        assertThat(countMessages()).isEqualTo(1);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("관리자 상담 종료: 종료 이력은 저장되고 푸시는 요청하지 않는다")
    void 상담_종료_푸시_요청_없음() {
        chatService.closeRoom(room.getId(), admin.getId());

        assertThat(countMessages()).isEqualTo(1);
        verifyNoInteractions(fcmService);
    }

    private ChatMessageRequest message() {
        return ChatMessageRequest.builder()
                .roomId(room.getId())
                .type(ChatMessageType.MESSAGE)
                .content("본문")
                .build();
    }

    private int countMessages() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM chat_messages WHERE room_id = ?", Integer.class, room.getId());
        return count == null ? 0 : count;
    }
}
