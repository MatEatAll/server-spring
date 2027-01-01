package com.eatall.backend.service.chat;

import com.eatall.backend.apiPayload.exception.handler.ChatExceptionHandler;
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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 채팅_테스트 {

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

    /** setAuthentication으로 넣은 인증이 같은 스레드의 다음 테스트로 새지 않게 지운다 */
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("현재 사용자의 문의 채팅방을 생성한다")
    void createRoom() {
        setAuthentication(1L);
        User customer = user(1L, "user", RoleType.ROLE_USER);
        ChatRoom savedRoom = ChatRoom.builder()
                .id(10L)
                .customer(customer)
                .title("user님의 1:1 문의")
                .build();

        given(chatRoomRepository.findByCustomerIdAndClosedFalse(1L)).willReturn(Optional.empty());
        given(userRepository.findById(1L)).willReturn(Optional.of(customer));
        given(chatRoomRepository.save(org.mockito.ArgumentMatchers.any(ChatRoom.class))).willReturn(savedRoom);

        ChatRoomResponse response = chatService.createRoom();

        assertThat(response.roomId()).isEqualTo(10L);
        assertThat(response.customerId()).isEqualTo(1L);
        assertThat(response.title()).isEqualTo("user님의 1:1 문의");
        verify(chatRoomRepository).save(org.mockito.ArgumentMatchers.any(ChatRoom.class));
    }

    @Test
    @DisplayName("일반 사용자는 자신의 채팅방 목록만 조회한다")
    void findRoomsForCurrentUser() {
        setAuthentication(1L);
        User customer = user(1L, "user", RoleType.ROLE_USER);
        ChatRoom room = ChatRoom.builder()
                .id(10L)
                .customer(customer)
                .title("문의")
                .build();

        given(userRepository.findById(1L)).willReturn(Optional.of(customer));
        given(chatRoomRepository.findAllByCustomerIdOrderByUpdatedAtDesc(eq(1L), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(room)));
        Page<ChatRoomResponse> responses =
                chatService.findRoomsForCurrentUser(PageRequest.of(0, 10));

        assertThat(responses).hasSize(1);
        assertThat(responses.getContent().get(0).roomId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("관리자는 모든 채팅방 목록을 조회한다")
    void adminFindsAllRooms() {
        setAuthentication(2L);
        User customer = user(1L, "user", RoleType.ROLE_USER);
        User admin = user(2L, "admin", RoleType.ROLE_ADMIN);
        ChatRoom room = ChatRoom.builder()
                .id(10L)
                .customer(customer)
                .title("문의")
                .build();

        given(userRepository.findById(2L)).willReturn(Optional.of(admin));
        given(chatRoomRepository.findAllByOrderByUpdatedAtDesc(any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(room)));

        Page<ChatRoomResponse> responses =
                chatService.findRoomsForCurrentUser(PageRequest.of(0, 10));

        assertThat(responses).hasSize(1);
        assertThat(responses.getContent().get(0).roomId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("MESSAGE는 채팅 메시지를 저장하고 방에 발행한다")
    void message() {
        Fixture fixture = fixture();
        given(chatRoomRepository.findById(100L)).willReturn(Optional.of(fixture.room()));
        given(userRepository.findById(1L)).willReturn(Optional.of(fixture.customer()));
        given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(invocation -> invocation.getArgument(0));

        ChatMessageRequest request = ChatMessageRequest.builder()
                .roomId(100L)
                .type(ChatMessageType.MESSAGE)
                .content("안녕하세요")
                .build();

        ChatMessageResponse response = chatService.handleMessage(1L, request);

        assertThat(response.type()).isEqualTo(ChatMessageType.MESSAGE);
        assertThat(response.senderType()).isEqualTo(SenderType.USER);
        assertThat(response.content()).isEqualTo("안녕하세요");
        verify(chatMessagePublisher).publishToRoom(100L, response);
    }

    @Test
    @DisplayName("READ는 메시지를 저장하지 않고 읽음 상태를 갱신한 뒤 이벤트만 발행한다")
    void read() {
        Fixture fixture = fixture();
        given(chatRoomRepository.findById(100L)).willReturn(Optional.of(fixture.room()));
        given(userRepository.findById(1L)).willReturn(Optional.of(fixture.customer()));
        given(chatReadStatusRepository.findByRoomIdAndUserId(100L, 1L)).willReturn(Optional.empty());

        ChatMessageRequest request = ChatMessageRequest.builder()
                .roomId(100L)
                .type(ChatMessageType.READ)
                .lastReadMessageId(55L)
                .build();

        ChatMessageResponse response = chatService.handleMessage(1L, request);

        assertThat(response.type()).isEqualTo(ChatMessageType.READ);
        assertThat(response.lastReadMessageId()).isEqualTo(55L);
        verify(chatReadStatusRepository).save(any(ChatReadStatus.class));
        verify(chatMessagePublisher).publishToRoom(100L, response);
    }

    @Test
    @DisplayName("CLOSE는 채팅방을 종료하고 종료 이력을 저장한다")
    void close() {
        Fixture fixture = fixture();
        given(chatRoomRepository.findById(100L)).willReturn(Optional.of(fixture.room()));
        given(userRepository.findById(2L)).willReturn(Optional.of(fixture.admin()));
        given(chatMessageRepository.save(any(ChatMessage.class))).willAnswer(invocation -> invocation.getArgument(0));

        ChatMessageRequest request = ChatMessageRequest.builder()
                .roomId(100L)
                .type(ChatMessageType.CLOSE)
                .build();

        ChatMessageResponse response = chatService.handleMessage(2L, request);

        assertThat(fixture.room().isClosed()).isTrue();
        assertThat(response.type()).isEqualTo(ChatMessageType.CLOSE);
        assertThat(response.senderType()).isEqualTo(SenderType.ADMIN);
        verify(chatMessagePublisher).publishToRoom(100L, response);
    }

    @Test
    @DisplayName("종료된 채팅방에는 MESSAGE를 보낼 수 없다")
    void cannotMessageClosedRoom() {
        Fixture fixture = fixture();
        fixture.room().close();
        given(chatRoomRepository.findById(100L)).willReturn(Optional.of(fixture.room()));

        ChatMessageRequest request = ChatMessageRequest.builder()
                .roomId(100L)
                .type(ChatMessageType.MESSAGE)
                .content("다시 문의")
                .build();

        assertThatThrownBy(() -> chatService.handleMessage(1L, request))
                .isInstanceOf(ChatExceptionHandler.class);
    }

    private Fixture fixture() {
        User customer = user(1L, "user", RoleType.ROLE_USER);
        User admin = user(2L, "admin", RoleType.ROLE_ADMIN);
        ChatRoom room = ChatRoom.builder()
                .id(100L)
                .customer(customer)
                .title("문의")
                .build();
        return new Fixture(customer, admin, room);
    }

    private void setAuthentication(Long userId) {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(String.valueOf(userId), "", List.of())
        );
    }

    private User user(Long id, String nickname, RoleType roleType) {
        return User.builder()
                .id(id)
                .nickname(nickname)
                .email(nickname + "@test.com")
                .roleName(roleType)
                .build();
    }

    private record Fixture(User customer, User admin, ChatRoom room) {
    }


}
