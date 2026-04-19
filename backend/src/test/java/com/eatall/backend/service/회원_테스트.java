package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 회원_테스트 {

    @InjectMocks
    private UserService userService;

    @Mock
    private UserRepository userRepository;

    @DisplayName("닉네임 중복 검증 시 예외 발생 처리 테스트")
    @Test
    void 닉네임_중복_검증_예외_테스트() {
        // given
        String nickname = "duplicateUser";
        
        // Mocking: existsByNickname이 true를 반환하도록 설정 (중복된 닉네임)
        given(userRepository.existsByNickname(nickname)).willReturn(true);

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.verifyNickname(nickname);
        });

        Assertions.assertEquals(ErrorStatus.NICKNAME_ALREADY_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(userRepository, times(1)).existsByNickname(nickname);
    }

    @DisplayName("회원 닉네임 검색 시 파라미터가 비어있을 때 예외 처리 테스트")
    @Test
    void 닉네임_검색_파라미터_예외_테스트() {
        // given
        String emptyNickname = "   ";

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.searchUsers(emptyNickname);
        });

        Assertions.assertEquals(ErrorStatus.INVALID_SEARCH_KEYWORD.getReason().getCode(), exception.getErrorReason().getCode());

        // null test
        UserExceptionHandler exception2 = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.searchUsers(null);
        });

        Assertions.assertEquals(ErrorStatus.INVALID_SEARCH_KEYWORD.getReason().getCode(), exception2.getErrorReason().getCode());
    }

    @DisplayName("회원 닉네임 검색 결과가 없을 때 예외 처리 테스트")
    @Test
    void 닉네임_검색_결과_없음_예외_테스트() {
        // given
        String notExistingNickname = "notExistingUser12345";

        // Mocking: 검색 결과가 빈 리스트 반환
        given(userRepository.searchByNickname(notExistingNickname)).willReturn(Collections.emptyList());

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.searchUsers(notExistingNickname);
        });

        Assertions.assertEquals(ErrorStatus.USER_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(userRepository, times(1)).searchByNickname(notExistingNickname);
    }
}