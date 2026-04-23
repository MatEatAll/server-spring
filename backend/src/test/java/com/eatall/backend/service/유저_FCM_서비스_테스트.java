package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Notification;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.NotificationRepository;
import com.eatall.backend.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class 유저_FCM_서비스_테스트 {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired
    private FcmService fcmService;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .nickname("fcm-test-user")
                .email("fcm-test@example.com")
                .provider(SocialType.KAKAO)
                .roleName(RoleType.ROLE_USER)
                .isNotificationEnabled(false) // 기본값 false
                .build();
        userRepository.save(testUser);
    }

    @DisplayName("FCM 토큰 업데이트 테스트")
    @Test
    void FCM_토큰을_업데이트한다() {
        // given
        String newFcmToken = "new-sample-fcm-token";

        // when
        userService.updateFcmToken(testUser.getId(), newFcmToken);

        // then
        User updatedUser = userRepository.findById(testUser.getId()).get();
        Assertions.assertEquals(newFcmToken, updatedUser.getFcmToken());
    }

    @DisplayName("알림 수신 설정 변경 테스트")
    @Test
    void 알림_수신_설정을_변경한다() {
        // given
        Boolean newSetting = true;

        // when
        userService.updateNotificationSetting(testUser.getId(), false);
        userService.updateNotificationSetting(testUser.getId(), newSetting);

        // then
        User updatedUser = userRepository.findById(testUser.getId()).get();
        Assertions.assertEquals(newSetting, updatedUser.getIsNotificationEnabled());
    }

    @DisplayName("FCM 토큰 삭제 테스트")
    @Test
    void FCM_토큰을_삭제한다() {
        // given
        testUser.updateFcmToken("existing-token");
        userRepository.saveAndFlush(testUser);

        // when
        userService.clearFcmToken(testUser.getId());

        // then
        User updatedUser = userRepository.findById(testUser.getId()).get();
        Assertions.assertNull(updatedUser.getFcmToken());
    }

    @DisplayName("FCM 전송 전 알림 엔티티를 저장하고 payload 메타데이터를 구성한다")
    @Test
    void 알림_엔티티를_저장한다() {
        // given
        Long eventId = 123L;

        // when
        ReflectionTestUtils.invokeMethod(
                fcmService,
                "sendToUserInternal",
                testUser,
                NotificationType.MAP_INVITATION,
                "보낸이",
                "테스트 지도",
                eventId
        );

        // then
        Notification notification = notificationRepository.findAll().stream()
                .findFirst()
                .orElseThrow();

        Assertions.assertEquals(testUser.getId(), notification.getReceiver().getId());
        Assertions.assertEquals(NotificationType.MAP_INVITATION, notification.getType());
        Assertions.assertEquals("보낸이님으로부터의 초대", notification.getTitle());
        Assertions.assertEquals("테스트 지도 지도에 참여해보세요!", notification.getBody());
        Assertions.assertEquals(eventId, notification.getEventId());
        Assertions.assertFalse(notification.getIsRead());
    }
}
