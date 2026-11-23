package com.eatall.backend.service;

import com.eatall.backend.apiPayload.exception.handler.AdminExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.adminDto.AdminRequestDTO;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("관리자 서비스 테스트 - 권한 기반 처리 (Mock)")
class 관리자_테스트 {

    @InjectMocks
    private AdminService adminService;

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private JwtTokenProvider jwtTokenProvider;
    @Mock
    private RedisUtil redisUtil;
    @Mock
    private RedisTtlProperties redisTtlProperties;

    @Test
    @DisplayName("테스트 토큰 발급 성공 - 대상 유저 권한으로 발급하고 refresh token을 Redis에 저장")
    void issueTestToken_Success() {
        // given
        User member = User.builder().id(5L).nickname("member").roleName(RoleType.ROLE_USER).build();
        given(userRepository.findById(5L)).willReturn(Optional.of(member));
        JwtToken token = mock(JwtToken.class);
        given(token.getRefreshToken()).willReturn("refresh");
        given(jwtTokenProvider.generateToken(5L, List.of("ROLE_USER"))).willReturn(token);
        given(redisTtlProperties.getRefreshTokenDays()).willReturn(60L);

        // when
        AdminResponseDTO.Login result = adminService.issueTestToken(5L);

        // then
        assertNotNull(result);
        verify(redisUtil).set(RedisKeyPrefix.REFRESH_TOKEN.with("5"), "refresh", 60L, TimeUnit.DAYS);
    }

    @Test
    @DisplayName("테스트 토큰 발급 실패 - 존재하지 않는 유저")
    void issueTestToken_Fail_UserNotExists() {
        given(userRepository.findById(99L)).willReturn(Optional.empty());

        assertThrows(UserExceptionHandler.class, () -> adminService.issueTestToken(99L));
        verifyNoInteractions(jwtTokenProvider, redisUtil);
    }

    @Test
    @DisplayName("관리자 로그인 성공")
    void login_Success() {
        // given
        AdminRequestDTO.Login request = mock(AdminRequestDTO.Login.class);
        given(request.getAdminName()).willReturn("adminUser");
        given(request.getPassword()).willReturn("password123");

        User admin = User.builder()
                .id(1L)
                .nickname("adminUser")
                .password("encoded123")
                .roleName(RoleType.ROLE_ADMIN)
                .build();
                
        given(userRepository.findByNickname("adminUser")).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("password123", "encoded123")).willReturn(true);
        
        JwtToken mockToken = mock(JwtToken.class);
        given(jwtTokenProvider.generateToken(1L, List.of("ROLE_ADMIN"))).willReturn(mockToken);

        // when
        AdminResponseDTO.Login result = adminService.login(request);

        // then
        assertNotNull(result);
        verify(jwtTokenProvider, times(1)).generateToken(1L, List.of("ROLE_ADMIN"));
    }

    @Test
    @DisplayName("관리자 로그인 실패 - 존재하지 않는 관리자")
    void login_Fail_AdminNotExists() {
        // given
        AdminRequestDTO.Login request = mock(AdminRequestDTO.Login.class);
        given(request.getAdminName()).willReturn("unknownUser");

        given(userRepository.findByNickname("unknownUser")).willReturn(Optional.empty());

        // when & then
        assertThrows(AdminExceptionHandler.class, () -> adminService.login(request));
    }

    @Test
    @DisplayName("관리자 로그인 실패 - 비밀번호 불일치")
    void login_Fail_InvalidPassword() {
        // given
        AdminRequestDTO.Login request = mock(AdminRequestDTO.Login.class);
        given(request.getAdminName()).willReturn("adminUser");
        given(request.getPassword()).willReturn("wrongPass");

        User admin = User.builder()
                .id(1L)
                .nickname("adminUser")
                .password("encoded123")
                .roleName(RoleType.ROLE_ADMIN)
                .build();
                
        given(userRepository.findByNickname("adminUser")).willReturn(Optional.of(admin));
        given(passwordEncoder.matches("wrongPass", "encoded123")).willReturn(false);

        // when & then
        assertThrows(AdminExceptionHandler.class, () -> adminService.login(request));
    }
}
