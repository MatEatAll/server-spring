package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Notification;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.NotificationRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.notification.NotificationMessage;
import com.eatall.backend.service.notification.NotificationMessageFactory;
import com.google.firebase.messaging.Message;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #198 참여 요청·수락 알림의 문구와 FCM data 키 (#177 초대 알림과 같은 방식: 기본 5개 키 + 종류별 추가 키)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("참여 요청 알림 메시지 (#198)")
class 참여_요청_알림_메시지_테스트 {

    @Mock
    private UserService userService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private NotificationRepository notificationRepository;

    private final NotificationMessageFactory factory = new NotificationMessageFactory();
    private FcmService fcmService;

    @BeforeEach
    void setUp() {
        fcmService = new FcmService(userService, userRepository, mapParticipationRepository, notificationRepository, factory);
    }

    @Test
    @DisplayName("MAP_JOIN_REQUEST 문구: '{요청자}님의 참여 요청' / '{지도} 지도에 참여를 요청했어요.'")
    void 참여요청_알림_문구() {
        NotificationMessage message = factory.create(NotificationType.MAP_JOIN_REQUEST, "먹보", "성수 맛집");
        assertThat(message.title()).isEqualTo("먹보님의 참여 요청");
        assertThat(message.body()).isEqualTo("성수 맛집 지도에 참여를 요청했어요.");
    }

    @Test
    @DisplayName("MAP_JOIN_ACCEPTED 문구: '{소유자}님이 참여 요청을 수락했어요' / '{지도} 지도에 참여했어요.'")
    void 참여요청_수락_알림_문구() {
        NotificationMessage message = factory.create(NotificationType.MAP_JOIN_ACCEPTED, "지도주인", "성수 맛집");
        assertThat(message.title()).isEqualTo("지도주인님이 참여 요청을 수락했어요");
        assertThat(message.body()).isEqualTo("성수 맛집 지도에 참여했어요.");
    }

    @Test
    @DisplayName("MAP_JOIN_REQUEST data: 기본 5개 키 + requesterId·requesterNickname·mapId·mapName (모두 문자열)")
    void 참여요청_알림_data_키() {
        Notification notification = notification(901L, NotificationType.MAP_JOIN_REQUEST, 31L, "먹보님의 참여 요청", "성수 맛집 지도에 참여를 요청했어요.");
        Map<String, String> extra = FcmService.extraData(
                "requesterId", 7L, "requesterNickname", "먹보", "mapId", 12L, "mapName", "성수 맛집");

        Message message = fcmService.buildMessage("token-1", notification, extra);

        assertThat(dataOf(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "title", "먹보님의 참여 요청",
                "body", "성수 맛집 지도에 참여를 요청했어요.",
                "notificationId", "901",
                "eventType", "MAP_JOIN_REQUEST",
                "eventId", "31",
                "requesterId", "7",
                "requesterNickname", "먹보",
                "mapId", "12",
                "mapName", "성수 맛집"));
    }

    @Test
    @DisplayName("MAP_JOIN_ACCEPTED data: 기본 5개 키 + mapId·mapName·ownerNickname (모두 문자열)")
    void 참여요청_수락_알림_data_키() {
        Notification notification = notification(902L, NotificationType.MAP_JOIN_ACCEPTED, 31L, "지도주인님이 참여 요청을 수락했어요", "성수 맛집 지도에 참여했어요.");
        Map<String, String> extra = FcmService.extraData(
                "mapId", 12L, "mapName", "성수 맛집", "ownerNickname", "지도주인");

        Message message = fcmService.buildMessage("token-1", notification, extra);

        assertThat(dataOf(message)).containsExactlyInAnyOrderEntriesOf(Map.of(
                "title", "지도주인님이 참여 요청을 수락했어요",
                "body", "성수 맛집 지도에 참여했어요.",
                "notificationId", "902",
                "eventType", "MAP_JOIN_ACCEPTED",
                "eventId", "31",
                "mapId", "12",
                "mapName", "성수 맛집",
                "ownerNickname", "지도주인"));
    }

    @Test
    @DisplayName("새 알림 종류는 기존 종류 뒤에 붙고 기존 종류 이름·순서는 그대로다")
    void 기존_알림_종류_그대로() {
        assertThat(NotificationType.values()).startsWith(
                NotificationType.MAP_INVITATION,
                NotificationType.MARKER_CREATED,
                NotificationType.REVIEW_CREATED,
                NotificationType.CHAT_MESSAGE_RECEIVED,
                NotificationType.NOTICE_CREATED,
                NotificationType.INQUIRY_ANSWERED);
        assertThat(NotificationType.values()).endsWith(NotificationType.MAP_JOIN_REQUEST, NotificationType.MAP_JOIN_ACCEPTED);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> dataOf(Message message) {
        return (Map<String, String>) ReflectionTestUtils.getField(message, "data");
    }

    private static Notification notification(Long id, NotificationType type, Long eventId, String title, String body) {
        Notification notification = Notification.builder()
                .type(type)
                .title(title)
                .body(body)
                .eventId(eventId)
                .build();
        ReflectionTestUtils.setField(notification, "id", id);
        return notification;
    }
}
