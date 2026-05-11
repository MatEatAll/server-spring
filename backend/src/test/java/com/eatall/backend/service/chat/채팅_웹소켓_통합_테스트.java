package com.eatall.backend.service.chat;

import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.chat.ChatRoom;
import com.eatall.backend.domain.entity.chat.ChatMessageType;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.chatdto.ChatMessageRequest;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "file.review-upload.path=${user.dir}/uploads/test-images",
                "file.review-upload.base-url=/api/reviews/images",
                "file.profile-upload.path=${user.dir}/uploads/test-profiles",
                "file.profile-upload.base-url=/api/users/profile-images",
                "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
                "file.review-upload.max-file-size=10485760"
        }
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class 채팅_웹소켓_통합_테스트 {

    @LocalServerPort
    private int port;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ChatRoomRepository chatRoomRepository;

    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    private User customer;
    private User admin;
    private ChatRoom room;

    @BeforeEach
    void setUp() {
        chatRoomRepository.deleteAll();
        userRepository.deleteAll();

        customer = userRepository.save(User.builder()
                .nickname("ws-user")
                .email("ws-user@test.com")
                .roleName(RoleType.ROLE_USER)
                .build());
        admin = userRepository.save(User.builder()
                .nickname("ws-admin")
                .email("ws-admin@test.com")
                .roleName(RoleType.ROLE_ADMIN)
                .build());
        room = chatRoomRepository.save(ChatRoom.builder()
                .customer(customer)
                .title("웹소켓 문의")
                .build());
    }

    @Test
    @DisplayName("STOMP 구독자가 /pub/chat/message로 보낸 MESSAGE를 /sub/chat/room/{roomId}에서 수신한다")
    void sendAndSubscribe() throws Exception {
        WebSocketStompClient stompClient = new WebSocketStompClient(new StandardWebSocketClient());
        MappingJackson2MessageConverter messageConverter = new MappingJackson2MessageConverter();
        messageConverter.setObjectMapper(new ObjectMapper().registerModule(new JavaTimeModule()));
        stompClient.setMessageConverter(messageConverter);

        JwtToken token = jwtTokenProvider.generateToken(customer.getId(), List.of(RoleType.ROLE_USER.name()));
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + token.getAccessToken());

        StompSession session = stompClient
                .connectAsync(url(), new WebSocketHttpHeaders(), connectHeaders, new StompSessionHandlerAdapter() {})
                .get(3, TimeUnit.SECONDS);

        CompletableFuture<ChatMessageResponse> received = new CompletableFuture<>();
        session.subscribe("/sub/chat/room/" + room.getId(), new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return ChatMessageResponse.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                received.complete((ChatMessageResponse) payload);
            }
        });
        Thread.sleep(300);

        session.send("/pub/chat/message", ChatMessageRequest.builder()
                .roomId(room.getId())
                .type(ChatMessageType.MESSAGE)
                .content("실시간 문의입니다")
                .build());

        ChatMessageResponse response = received.get(3, TimeUnit.SECONDS);

        assertThat(response.roomId()).isEqualTo(room.getId());
        assertThat(response.type()).isEqualTo(ChatMessageType.MESSAGE);
        assertThat(response.senderId()).isEqualTo(customer.getId());
        assertThat(response.content()).isEqualTo("실시간 문의입니다");

        session.disconnect();
        stompClient.stop();
    }

    private String url() {
        return "ws://localhost:" + port + "/ws/chat";
    }
}
