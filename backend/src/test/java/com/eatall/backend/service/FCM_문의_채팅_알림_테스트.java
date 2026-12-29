package com.eatall.backend.service;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #202 문의 채팅 답변 알림(CHAT_MESSAGE_RECEIVED)이 FCM까지 가는 모양을 확인한다.
 * - 알림 수신을 켠 사용자에게는 #177 방식 data(기본 5개 키 + roomId·messageId·senderNickname)로 보낸다.
 * - 알림 수신을 끈 사용자에게는 보내지 않는다.
 * 방식은 FCM_지도_멤버_알림_테스트와 같다(@Async 프록시를 벗겨 테스트 스레드에서 호출, Firebase static mock).
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@DisplayName("FCM 문의 채팅 답변 알림 (#202)")
class FCM_문의_채팅_알림_테스트 {

    @Autowired
    private FcmService fcmService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<Long> createdUserIds = new ArrayList<>();

    @AfterEach
    void tearDown() {
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE receiver_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    @Test
    @DisplayName("알림을 켠 사용자: CHAT_MESSAGE_RECEIVED로 보내고 data에 기본 5개 키와 roomId·messageId·senderNickname이 문자열로 들어간다")
    void 알림_켠_사용자_전송과_data() throws Exception {
        User customer = saveUser(true);
        FcmService target = AopTestUtils.getTargetObject(fcmService);

        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            FirebaseMessaging messaging = stubFirebase(firebaseApp, firebaseMessaging);

            target.sendToUser(NotificationType.CHAT_MESSAGE_RECEIVED, customer, "관리자", "user님의 1:1 문의", 555L,
                    FcmService.extraData("roomId", 100L, "messageId", 555L, "senderNickname", "관리자"));

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, times(1)).send(captor.capture());
            Message message = captor.getValue();
            assertThat(ReflectionTestUtils.getField(message, "token")).isEqualTo(customer.getFcmToken());

            Map<String, String> data = dataOf(message);
            assertThat(data).containsOnlyKeys(
                    "title", "body", "notificationId", "eventType", "eventId", "roomId", "messageId", "senderNickname");
            assertThat(data).containsEntry("eventType", "CHAT_MESSAGE_RECEIVED")
                    .containsEntry("eventId", "555")
                    .containsEntry("roomId", "100")
                    .containsEntry("messageId", "555")
                    .containsEntry("senderNickname", "관리자")
                    .containsEntry("title", "관리자님의 새 메시지")
                    .containsEntry("body", "user님의 1:1 문의 대화에 새 메시지가 도착했어요.");
            assertThat(data.get("notificationId")).matches("\\d+");
        }
    }

    @Test
    @DisplayName("알림을 끈 사용자: FCM으로 보내지 않는다")
    void 알림_끈_사용자_전송_없음() throws Exception {
        User customer = saveUser(false);
        FcmService target = AopTestUtils.getTargetObject(fcmService);

        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            FirebaseMessaging messaging = stubFirebase(firebaseApp, firebaseMessaging);

            target.sendToUser(NotificationType.CHAT_MESSAGE_RECEIVED, customer, "관리자", "user님의 1:1 문의", 555L,
                    FcmService.extraData("roomId", 100L, "messageId", 555L, "senderNickname", "관리자"));

            verify(messaging, never()).send(any(Message.class));
        }
    }

    private User saveUser(boolean notificationEnabled) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .nickname("chat-push-" + suffix)
                .email("chat-push-" + suffix + "@test.com")
                .roleName(RoleType.ROLE_USER)
                .fcmToken("token-chat-push-" + suffix)
                .isNotificationEnabled(notificationEnabled)
                .build());
        createdUserIds.add(user.getId());
        return user;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> dataOf(Message message) {
        return (Map<String, String>) ReflectionTestUtils.getField(message, "data");
    }

    private FirebaseMessaging stubFirebase(MockedStatic<FirebaseApp> firebaseApp,
                                           MockedStatic<FirebaseMessaging> firebaseMessaging) throws Exception {
        firebaseApp.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        firebaseMessaging.when(FirebaseMessaging::getInstance).thenReturn(messaging);
        when(messaging.send(any(Message.class))).thenReturn("projects/test/messages/1");
        return messaging;
    }
}
