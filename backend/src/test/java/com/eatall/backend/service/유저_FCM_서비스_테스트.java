package com.eatall.backend.service;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class 유저_FCM_서비스_테스트 {

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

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
}
