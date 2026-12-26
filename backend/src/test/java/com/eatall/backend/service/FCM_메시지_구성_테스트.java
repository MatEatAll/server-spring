package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Notification;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.NotificationRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.notification.NotificationMessageFactory;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.HashMap;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #177 FCM 메시지 구성(priority HIGH, data 키)과 지도 멤버 알림의 수신자별 예외 격리
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FCM 메시지 구성 (#177)")
class FCM_메시지_구성_테스트 {

    @Mock
    private UserService userService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private NotificationRepository notificationRepository;

    private FcmService fcmService;

    @BeforeEach
    void setUp() {
        fcmService = new FcmService(userService, userRepository, mapParticipationRepository,
                notificationRepository, new NotificationMessageFactory());
    }

    @Test
    @DisplayName("전송 메시지에 Android priority HIGH가 붙는다")
    void 안드로이드_우선순위_HIGH() {
        Message message = fcmService.buildMessage("token-1", notification(1L, NotificationType.MARKER_CREATED, 10L), java.util.Map.of());

        Object android = ReflectionTestUtils.getField(message, "androidConfig");
        assertThat(android).isNotNull();
        assertThat(ReflectionTestUtils.getField(android, "priority")).isEqualTo("high");
    }

    @Test
    @DisplayName("추가 data가 없으면 기존 5개 키만 기존 형식 그대로 보낸다")
    void 기존_키_5개_그대로() {
        Message message = fcmService.buildMessage("token-1", notification(7L, NotificationType.MAP_INVITATION, null), java.util.Map.of());

        assertThat(dataOf(message)).containsExactlyInAnyOrderEntriesOf(java.util.Map.of(
                "title", "제목",
                "body", "본문",
                "notificationId", "7",
                "eventType", "MAP_INVITATION",
                "eventId", ""));
    }

    @Test
    @DisplayName("추가 data는 기존 5개 키를 덮어쓰지 못하고, null 값은 빈 문자열이 된다")
    void 추가_data는_기존_키를_덮어쓰지_못함() {
        java.util.Map<String, String> extra = new HashMap<>();
        extra.put("eventId", "999");
        extra.put("title", "바뀐 제목");
        extra.put("mapId", "12");
        extra.put("mapName", null);

        Message message = fcmService.buildMessage("token-1", notification(3L, NotificationType.MARKER_CREATED, 40L), extra);

        assertThat(dataOf(message))
                .containsEntry("eventId", "40")
                .containsEntry("title", "제목")
                .containsEntry("mapId", "12")
                .containsEntry("mapName", "")
                .hasSize(7);
    }

    @Test
    @DisplayName("extraData 헬퍼는 값을 문자열로 바꾸고 null은 빈 문자열로 바꾼다")
    void extraData_헬퍼() {
        assertThat(FcmService.extraData("mapId", 12L, "markerId", null, "mapName", "성수 맛집"))
                .containsExactly(
                        java.util.Map.entry("mapId", "12"),
                        java.util.Map.entry("markerId", ""),
                        java.util.Map.entry("mapName", "성수 맛집"));
        assertThatThrownBy(() -> FcmService.extraData("mapId"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("지도 멤버 알림: 한 수신자 처리에서 예외가 나도 나머지 수신자에게는 전송한다")
    void 수신자별_예외_격리() throws Exception {
        Map map = Map.builder().id(5L).title("지도").description("설명").build();
        User actor = user(1L, "actor", "token-actor");
        User broken = user(2L, "broken", "token-broken");
        User healthy = user(3L, "healthy", "token-healthy");
        given(mapParticipationRepository.findAllWithUserByMapId(5L)).willReturn(List.of(
                participation(map, actor, MapRole.OWNER),
                participation(map, broken, MapRole.MEMBER),
                participation(map, healthy, MapRole.MEMBER)));
        given(notificationRepository.save(any(Notification.class)))
                .willThrow(new IllegalStateException("저장 실패"))
                .willAnswer(invocation -> {
                    Notification saved = invocation.getArgument(0);
                    ReflectionTestUtils.setField(saved, "id", 100L);
                    return saved;
                });

        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            firebaseApp.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
            FirebaseMessaging messaging = mock(FirebaseMessaging.class);
            firebaseMessaging.when(FirebaseMessaging::getInstance).thenReturn(messaging);
            when(messaging.send(any(Message.class))).thenReturn("projects/test/messages/1");

            assertThatCode(() -> fcmService.sendToMapMembers(
                    NotificationType.MARKER_CREATED, 5L, 1L, "actor", "지도", 9L, FcmService.extraData("mapId", 5L)))
                    .doesNotThrowAnyException();

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, times(1)).send(captor.capture());
            assertThat(ReflectionTestUtils.getField(captor.getValue(), "token")).isEqualTo("token-healthy");
            assertThat(dataOf(captor.getValue())).containsEntry("mapId", "5");
        }
        verify(notificationRepository, times(2)).save(any(Notification.class));
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, String> dataOf(Message message) {
        return (java.util.Map<String, String>) ReflectionTestUtils.getField(message, "data");
    }

    private static Notification notification(Long id, NotificationType type, Long eventId) {
        Notification notification = Notification.builder()
                .type(type)
                .title("제목")
                .body("본문")
                .eventId(eventId)
                .build();
        ReflectionTestUtils.setField(notification, "id", id);
        return notification;
    }

    private static User user(Long id, String nickname, String fcmToken) {
        return User.builder()
                .id(id)
                .nickname(nickname)
                .roleName(RoleType.ROLE_USER)
                .fcmToken(fcmToken)
                .isNotificationEnabled(true)
                .build();
    }

    private static MapParticipation participation(Map map, User user, MapRole role) {
        return MapParticipation.builder().map(map).user(user).role(role).build();
    }
}
