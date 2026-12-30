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

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #204 사용자 차단 R5: 내가 차단한 사람이 내 지도에 마커·리뷰를 올려도 나에게는 MARKER_CREATED·REVIEW_CREATED 알림이 가지 않는다.
 * 다른 멤버에게는 그대로 간다. 알림 종류·데이터 키는 바뀌지 않는다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FCM 지도 멤버 알림 - 차단한 멤버 제외 (#204)")
class FCM_차단_알림_제외_테스트 {

    @Mock
    private UserService userService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private NotificationRepository notificationRepository;

    private FcmService fcmService;

    private final Map map = Map.builder().id(5L).title("지도").description("설명").build();
    private final User actor = user(1L, "actor", "token-actor");
    private final User blocker = user(2L, "blocker", "token-blocker");
    private final User member = user(3L, "member", "token-member");

    @BeforeEach
    void setUp() {
        fcmService = new FcmService(userService, userRepository, mapParticipationRepository,
                notificationRepository, new NotificationMessageFactory());
    }

    @Test
    @DisplayName("리뷰 알림: 행위자를 차단한 멤버에게는 알림 행도 푸시도 없고, 다른 멤버에게만 간다")
    void 리뷰_알림_차단한_멤버_제외() throws Exception {
        List<String> tokens = sendAndCaptureTokens(NotificationType.REVIEW_CREATED, List.of(blocker.getId()));

        assertThat(tokens).containsExactly("token-member");
        verify(notificationRepository, times(1)).save(any(Notification.class));
    }

    @Test
    @DisplayName("마커 알림: 행위자를 차단한 멤버에게는 가지 않는다")
    void 마커_알림_차단한_멤버_제외() throws Exception {
        List<String> tokens = sendAndCaptureTokens(NotificationType.MARKER_CREATED, List.of(blocker.getId()));

        assertThat(tokens).containsExactly("token-member");
    }

    @Test
    @DisplayName("차단한 멤버가 없으면 행위자를 뺀 모든 멤버에게 간다(기존 동작)")
    void 차단_없으면_모두에게() throws Exception {
        List<String> tokens = sendAndCaptureTokens(NotificationType.REVIEW_CREATED, List.of());

        assertThat(tokens).containsExactlyInAnyOrder("token-blocker", "token-member");
        verify(notificationRepository, times(2)).save(any(Notification.class));
    }

    private List<String> sendAndCaptureTokens(NotificationType type, List<Long> blockerIds) throws Exception {
        given(mapParticipationRepository.findAllWithUserByMapId(5L)).willReturn(List.of(
                participation(actor, MapRole.OWNER),
                participation(blocker, MapRole.MEMBER),
                participation(member, MapRole.MEMBER)));
        given(mapParticipationRepository.findUserIdsBlockingInMap(5L, actor.getId())).willReturn(blockerIds);
        given(notificationRepository.save(any(Notification.class))).willAnswer(invocation -> {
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

            fcmService.sendToMapMembers(type, 5L, actor.getId(), "actor", "가게", 9L,
                    FcmService.extraData("mapId", 5L));

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, org.mockito.Mockito.atLeast(0)).send(captor.capture());
            return captor.getAllValues().stream()
                    .map(message -> (String) ReflectionTestUtils.getField(message, "token"))
                    .toList();
        }
    }

    private MapParticipation participation(User user, MapRole role) {
        return MapParticipation.builder().map(map).user(user).role(role).build();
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
}
