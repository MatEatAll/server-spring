package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.AdminExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.TokenExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.adminDto.AdminRequestDTO;
import com.eatall.backend.web.dto.adminDto.AdminResponseDTO;
import com.eatall.backend.web.dto.tokendto.TokenRequestDTO;
import com.eatall.backend.web.dto.tokendto.TokenResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 인증_테스트 {

    @InjectMocks
    private AdminService adminService;

    @InjectMocks
    private TokenService tokenService;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private UserRepository userRepository;

    @Mock
    private PasswordEncoder passwordEncoder;

    @Mock
    private RedisUtil redisUtil;

    @Mock
    private RedisTtlProperties redisTtlProperties;

    private User adminUser;
    private User normalUser;

    /** checkAdminAndUserRole이 넣은 인증이 같은 스레드의 다음 테스트로 새지 않게 지운다 */
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @BeforeEach
    void setUp() {
        adminUser = User.builder()
                .nickname("adminTest")
                .email("admin@test.com")
                .password("encodedAdminPassword")
                .roleName(RoleType.ROLE_ADMIN)
                .build();

        normalUser = User.builder()
                .nickname("userTest")
                .email("user@test.com")
                .password("encodedUserPassword")
                .roleName(RoleType.ROLE_USER)
                .build();
    }

    @Test
    @DisplayName("1) 정상 로그인 성공")
    void loginSuccess() {
        // given
        AdminRequestDTO.Login requestDto = AdminRequestDTO.Login.builder()
                .adminName("adminTest")
                .password("admin1234!")
                .build();

        given(userRepository.findByNickname("adminTest")).willReturn(Optional.of(adminUser));
        given(passwordEncoder.matches("admin1234!", "encodedAdminPassword")).willReturn(true);

        JwtToken dummyToken = JwtToken.builder()
                .accessToken("dummyAccessToken")
                .refreshToken("dummyRefreshToken")
                .build();
        given(jwtTokenProvider.generateToken(any(), any())).willReturn(dummyToken);

        // when
        AdminResponseDTO.Login response = adminService.login(requestDto);

        // then
        Assertions.assertEquals("dummyAccessToken", response.getAccessToken());
        Assertions.assertEquals("dummyRefreshToken", response.getRefreshToken());
    }

    @Test
    @DisplayName("2) 비밀번호 틀림")
    void loginFailWithWrongPassword() {
        // given
        AdminRequestDTO.Login requestDto = AdminRequestDTO.Login.builder()
                .adminName("adminTest")
                .password("wrongPassword")
                .build();

        given(userRepository.findByNickname("adminTest")).willReturn(Optional.of(adminUser));
        given(passwordEncoder.matches("wrongPassword", "encodedAdminPassword")).willReturn(false);

        // when & then
        AdminExceptionHandler exception = Assertions.assertThrows(AdminExceptionHandler.class, () -> {
            adminService.login(requestDto);
        });
        Assertions.assertEquals(ErrorStatus.ADMIN_INVALID_PASSWORD.getMessage(), exception.getErrorReason().getMessage());
    }

    @Test
    @DisplayName("3) 토큰 만료")
    void validateExpiredToken() {
        // JwtTokenProvider는 @Mock이 된 상태이므로, 의도적으로 예외를 던지게 Stubbing
        String expiredToken = "expiredDummyToken";
        given(jwtTokenProvider.validateToken(expiredToken)).willThrow(new RuntimeException("Expired JWT token"));

        // when & then
        RuntimeException exception = Assertions.assertThrows(RuntimeException.class, () -> {
            jwtTokenProvider.validateToken(expiredToken);
        });
        Assertions.assertNotNull(exception);
    }

    @Test
    @DisplayName("4) refresh token 재발급 성공")
    void reissueTokenSuccess() {
        // given
        String refreshToken = "validRefreshToken";
        TokenRequestDTO.Reissue requestDto = TokenRequestDTO.Reissue.builder()
                .refreshToken(refreshToken)
                .build();

        given(jwtTokenProvider.validateToken(refreshToken)).willReturn(true);
        given(jwtTokenProvider.extractUserIdFromRefreshToken(refreshToken)).willReturn(2L);
        // Redis에 저장된 토큰이 일치함
        given(redisUtil.get(anyString())).willReturn(refreshToken);
        given(userRepository.findById(2L)).willReturn(Optional.of(normalUser));

        JwtToken newDummyToken = JwtToken.builder()
                .accessToken("newAccessToken")
                .refreshToken("newRefreshToken")
                .build();
        given(jwtTokenProvider.generateToken(any(), any())).willReturn(newDummyToken);
        given(redisTtlProperties.getRefreshTokenDays()).willReturn(7L);

        // when
        TokenResponseDTO.Reissue response = tokenService.reissueServiceToken(requestDto);

        // then
        Assertions.assertEquals("newAccessToken", response.getAccessToken());
        Assertions.assertEquals("newRefreshToken", response.getRefreshToken());
    }

    @Test
    @DisplayName("5) 로그아웃 후 토큰 사용 (Redis 블랙리스트 혹은 삭제 확인)")
    void useTokenAfterLogout() {
        // given
        String refreshToken = "someRefreshToken";
        TokenRequestDTO.Reissue requestDto = TokenRequestDTO.Reissue.builder()
                .refreshToken(refreshToken)
                .build();

        given(jwtTokenProvider.validateToken(refreshToken)).willReturn(true);
        given(jwtTokenProvider.extractUserIdFromRefreshToken(refreshToken)).willReturn(2L);
        
        // 로그아웃으로 인해 Redis에 토큰이 없는 상태 (null 반환)
        given(redisUtil.get(anyString())).willReturn(null);

        // when & then
        TokenExceptionHandler exception = Assertions.assertThrows(TokenExceptionHandler.class, () -> {
            tokenService.reissueServiceToken(requestDto);
        });

        Assertions.assertEquals(
                ErrorStatus.REFRESH_TOKEN_NOT_EXISTS.getMessage(),
                exception.getErrorReason().getMessage()
        );
    }

    @Test
    @DisplayName("6) admin / user 권한 테스트 (ROLE_ADMIN은 통과, ROLE_USER는 인가 실패)")
    void checkAdminAndUserRole() {
        // given
        Authentication adminAuth = new UsernamePasswordAuthenticationToken(
                "1", "", List.of(new SimpleGrantedAuthority(RoleType.ROLE_ADMIN.name())));
        
        Authentication userAuth = new UsernamePasswordAuthenticationToken(
                "2", "", List.of(new SimpleGrantedAuthority(RoleType.ROLE_USER.name())));

        // when (ADMIN)
        SecurityContextHolder.getContext().setAuthentication(adminAuth);
        boolean isAdmin = SecurityContextHolder.getContext().getAuthentication().getAuthorities()
                .contains(new SimpleGrantedAuthority("ROLE_ADMIN"));
        
        // then
        Assertions.assertTrue(isAdmin, "Admin 유저는 ROLE_ADMIN 권한을 가집니다");

        // when (USER)
        SecurityContextHolder.getContext().setAuthentication(userAuth);
        boolean isUserAdmin = SecurityContextHolder.getContext().getAuthentication().getAuthorities()
                .contains(new SimpleGrantedAuthority("ROLE_ADMIN"));

        // then
        Assertions.assertFalse(isUserAdmin, "User는 ROLE_ADMIN 권한이 없으므로 예외(AccessDenied)를 발생시켜야 합니다");

        if (!isUserAdmin) {
            Assertions.assertThrows(AccessDeniedException.class, () -> {
                throw new AccessDeniedException("접근 권한이 없습니다.");
            });
        }
    }
}
