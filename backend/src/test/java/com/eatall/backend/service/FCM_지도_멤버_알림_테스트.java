package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.Message;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * #177 지도 멤버 알림(@Async sendToMapMembers)이 세션 없는 스레드에서 지연 로딩 예외 없이
 * 수신자별 FCM 전송까지 가는지 확인한다.
 *
 * - 클래스·메서드에 @Transactional을 붙이지 않는다(붙이면 테스트 스레드에 세션이 열려 프록시가 초기화돼 재현되지 않음).
 * - @Async 프록시를 벗겨 실제 객체를 테스트 스레드에서 직접 부른다(static mock이 같은 스레드에서만 먹음).
 *   이때도 영속성 컨텍스트가 없으므로 @Async 실행 환경과 같다.
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@DisplayName("FCM 지도 멤버 알림 (#177)")
class FCM_지도_멤버_알림_테스트 {

    @Autowired
    private FcmService fcmService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private FcmService target;
    private User owner;
    private User memberA;
    private User memberB;
    private Map map;

    @BeforeEach
    void setUp() {
        target = AopTestUtils.getTargetObject(fcmService);
        String suffix = UUID.randomUUID().toString().substring(0, 8);

        owner = userRepository.save(user("owner-" + suffix, "token-owner-" + suffix));
        memberA = userRepository.save(user("memberA-" + suffix, "token-a-" + suffix));
        memberB = userRepository.save(user("memberB-" + suffix, "token-b-" + suffix));

        map = Map.builder()
                .title("성수 맛집")
                .description("주말 모임용")
                .default_authority(MapAuthority.READ)
                .build();
        map.getParticipations().add(participation(map, owner, MapRole.OWNER, MapAuthority.ALL));
        map.getParticipations().add(participation(map, memberA, MapRole.MEMBER, MapAuthority.READ));
        map.getParticipations().add(participation(map, memberB, MapRole.MEMBER, MapAuthority.READ));
        map = mapRepository.save(map);
    }

    @AfterEach
    void tearDown() {
        List<Long> userIds = List.of(owner.getId(), memberA.getId(), memberB.getId());
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM notifications WHERE receiver_id = ?", userId);
        }
        jdbcTemplate.update("DELETE FROM map_participation WHERE map_id = ?", map.getId());
        jdbcTemplate.update("DELETE FROM map WHERE id = ?", map.getId());
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    @Test
    @DisplayName("마커 등록 알림: 세션 없는 스레드에서도 지연 로딩 예외 없이 행위자를 뺀 멤버 2명에게 전송한다")
    void 마커_알림_지연_로딩_예외_없이_멤버별_전송() throws Exception {
        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            FirebaseMessaging messaging = stubFirebase(firebaseApp, firebaseMessaging);

            assertThatCode(() -> target.sendToMapMembers(
                    NotificationType.MARKER_CREATED, map.getId(), owner.getId(), owner.getNickname(), map.getTitle(), 99L))
                    .doesNotThrowAnyException();

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, times(2)).send(captor.capture());
            assertThat(captor.getAllValues())
                    .extracting(message -> ReflectionTestUtils.getField(message, "token"))
                    .containsExactlyInAnyOrder(memberA.getFcmToken(), memberB.getFcmToken());
        }

        assertThat(countNotifications(memberA)).isEqualTo(1);
        assertThat(countNotifications(memberB)).isEqualTo(1);
        assertThat(countNotifications(owner)).isZero();
    }

    @Test
    @DisplayName("리뷰 등록 알림: 멤버별로 전송되고 data에 mapId·markerId가 문자열로 더해지며 기존 5개 키와 priority HIGH가 붙는다")
    void 리뷰_알림_추가_data와_우선순위() throws Exception {
        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            FirebaseMessaging messaging = stubFirebase(firebaseApp, firebaseMessaging);

            assertThatCode(() -> target.sendToMapMembers(
                    NotificationType.REVIEW_CREATED, map.getId(), memberA.getId(), memberA.getNickname(), "테스트 식당", 77L,
                    FcmService.extraData("mapId", map.getId(), "markerId", 55L)))
                    .doesNotThrowAnyException();

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, times(2)).send(captor.capture());
            assertThat(captor.getAllValues())
                    .extracting(message -> ReflectionTestUtils.getField(message, "token"))
                    .containsExactlyInAnyOrder(owner.getFcmToken(), memberB.getFcmToken());

            for (Message message : captor.getAllValues()) {
                java.util.Map<String, String> data = dataOf(message);
                assertThat(data).containsOnlyKeys("title", "body", "notificationId", "eventType", "eventId", "mapId", "markerId");
                assertThat(data).containsEntry("eventType", "REVIEW_CREATED")
                        .containsEntry("eventId", "77")
                        .containsEntry("mapId", String.valueOf(map.getId()))
                        .containsEntry("markerId", "55");
                assertThat(data.get("notificationId")).matches("\\d+");
                assertThat(priorityOf(message)).isEqualTo("high");
            }
        }
    }

    @Test
    @DisplayName("초대 알림: 실제 엔티티를 받아 예외 없이 전송되고 data에 inviterNickname·mapName이 더해진다")
    void 초대_알림_추가_data() throws Exception {
        User invitee = userRepository.save(user("invitee-" + UUID.randomUUID().toString().substring(0, 8), "token-i-" + UUID.randomUUID()));
        try (MockedStatic<FirebaseApp> firebaseApp = mockStatic(FirebaseApp.class);
             MockedStatic<FirebaseMessaging> firebaseMessaging = mockStatic(FirebaseMessaging.class)) {
            FirebaseMessaging messaging = stubFirebase(firebaseApp, firebaseMessaging);

            target.sendToUser(NotificationType.MAP_INVITATION, invitee, owner.getNickname(), map.getTitle(), 31L,
                    FcmService.extraData("inviterNickname", owner.getNickname(), "mapName", map.getTitle()));

            ArgumentCaptor<Message> captor = ArgumentCaptor.forClass(Message.class);
            verify(messaging, times(1)).send(captor.capture());
            Message message = captor.getValue();
            assertThat(ReflectionTestUtils.getField(message, "token")).isEqualTo(invitee.getFcmToken());
            java.util.Map<String, String> data = dataOf(message);
            assertThat(data).containsEntry("eventType", "MAP_INVITATION")
                    .containsEntry("eventId", "31")
                    .containsEntry("inviterNickname", owner.getNickname())
                    .containsEntry("mapName", "성수 맛집");
            assertThat(priorityOf(message)).isEqualTo("high");
        } finally {
            jdbcTemplate.update("DELETE FROM notifications WHERE receiver_id = ?", invitee.getId());
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", invitee.getId());
        }
    }

    @SuppressWarnings("unchecked")
    private static java.util.Map<String, String> dataOf(Message message) {
        return (java.util.Map<String, String>) ReflectionTestUtils.getField(message, "data");
    }

    private static Object priorityOf(Message message) {
        Object android = ReflectionTestUtils.getField(message, "androidConfig");
        assertThat(android).isNotNull();
        return ReflectionTestUtils.getField(android, "priority");
    }

    private FirebaseMessaging stubFirebase(MockedStatic<FirebaseApp> firebaseApp,
                                           MockedStatic<FirebaseMessaging> firebaseMessaging) throws Exception {
        firebaseApp.when(FirebaseApp::getApps).thenReturn(List.of(mock(FirebaseApp.class)));
        FirebaseMessaging messaging = mock(FirebaseMessaging.class);
        firebaseMessaging.when(FirebaseMessaging::getInstance).thenReturn(messaging);
        when(messaging.send(any(Message.class))).thenReturn("projects/test/messages/1");
        return messaging;
    }

    private int countNotifications(User receiver) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM notifications WHERE receiver_id = ?", Integer.class, receiver.getId());
        return count == null ? 0 : count;
    }

    private static User user(String nickname, String fcmToken) {
        return User.builder()
                .nickname(nickname)
                .email(nickname + "@test.com")
                .roleName(RoleType.ROLE_USER)
                .fcmToken(fcmToken)
                .isNotificationEnabled(true)
                .build();
    }

    private static MapParticipation participation(Map map, User user, MapRole role, MapAuthority authority) {
        return MapParticipation.builder()
                .map(map)
                .user(user)
                .role(role)
                .authority(authority)
                .build();
    }
}
