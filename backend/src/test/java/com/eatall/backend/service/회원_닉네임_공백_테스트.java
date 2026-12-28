package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverUserInfoDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * #179 닉네임 중복 확인·가입에서 앞뒤 공백을 제거한 값으로 비교·저장한다.
 * DB에는 {@link #EXISTING} 닉네임이 이미 있다고 보고, existsByNickname은 정확히 같은 문자열일 때만 true를 돌려준다
 * (운영에서 뒤 공백 3개 요청이 OK200으로 통과한 것과 같은 조건).
 */
@ExtendWith(MockitoExtension.class)
class 회원_닉네임_공백_테스트 {

    private static final String EXISTING = "맛집 탐험가";

    @InjectMocks
    private UserService userService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private KakaoService kakaoService;

    @Mock
    private NaverLoginService naverLoginService;

    @Mock
    private RedisUtil redisUtil;

    @Mock
    private JwtTokenProvider jwtTokenProvider;

    @Mock
    private RedisTtlProperties redisTtlProperties;

    @Mock
    private FileService fileService;

    private void DB에_기존_닉네임이_있다() {
        given(userRepository.existsByNickname(anyString()))
                .willAnswer(invocation -> EXISTING.equals(invocation.getArgument(0)));
    }

    private void 저장과_토큰_발급이_된다() {
        given(userRepository.save(any(User.class))).willAnswer(invocation -> {
            User saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 100L);
            return saved;
        });
        given(jwtTokenProvider.generateToken(any(), any()))
                .willReturn(JwtToken.builder().accessToken("access").refreshToken("refresh").build());
        given(redisTtlProperties.getRefreshTokenDays()).willReturn(7L);
    }

    private void 미가입_카카오_계정() {
        given(kakaoService.getUserInfo("kakao-token"))
                .willReturn(KakaoUserInfoDTO.builder().email("new@example.com").defaultProfileImage(true).build());
        given(userRepository.findByEmail("new@example.com")).willReturn(Optional.empty());
    }

    private void 미가입_네이버_계정() {
        given(naverLoginService.getUserInfo("naver-token"))
                .willReturn(NaverUserInfoDTO.builder().email("new@example.com").build());
        given(userRepository.findByEmail("new@example.com")).willReturn(Optional.empty());
    }

    private static UserRequestDTO.Authentication 가입_요청(SocialType socialType, String nickname) {
        return UserRequestDTO.Authentication.builder()
                .socialAccessToken(socialType == SocialType.KAKAO ? "kakao-token" : "naver-token")
                .socialType(socialType)
                .nickname(nickname)
                .build();
    }

    // ===== 중복 확인 GET /api/user/verification =====

    @DisplayName("중복 확인: 기존 닉네임 앞뒤에 공백을 붙여도 기존 닉네임과 같은 USER400-2")
    @ParameterizedTest
    @ValueSource(strings = {"맛집 탐험가   ", "   맛집 탐험가", "  맛집 탐험가  ", "\t맛집 탐험가　"})
    void 중복확인_앞뒤_공백_기존닉네임_USER400_2(String nickname) {
        DB에_기존_닉네임이_있다();

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.verifyNickname(nickname));

        Assertions.assertEquals("USER400-2", exception.getErrorReason().getCode());
        Assertions.assertEquals(ErrorStatus.NICKNAME_ALREADY_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
    }

    @DisplayName("중복 확인: 가운데 공백은 그대로 두고 앞뒤만 뺀 값으로 조회한다")
    @Test
    void 중복확인_가운데_공백_유지() {
        given(userRepository.existsByNickname("새 닉네임  둘")).willReturn(false);

        userService.verifyNickname("  새 닉네임  둘 ");

        verify(userRepository).existsByNickname("새 닉네임  둘");
    }

    @DisplayName("중복 확인: 가운데 공백 위치가 다르면 다른 닉네임으로 본다")
    @Test
    void 중복확인_가운데_공백_다르면_통과() {
        DB에_기존_닉네임이_있다();

        Assertions.assertDoesNotThrow(() -> userService.verifyNickname("맛집탐험가"));
        Assertions.assertDoesNotThrow(() -> userService.verifyNickname("맛집  탐험가"));
    }

    // ===== 소셜 가입 POST /api/user/authorize =====

    @DisplayName("카카오 신규 가입: 앞뒤 공백이 붙은 기존 닉네임은 USER400-2로 거부하고 저장하지 않는다")
    @Test
    void 카카오_가입_앞뒤_공백_기존닉네임_거부() {
        미가입_카카오_계정();
        DB에_기존_닉네임이_있다();

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(가입_요청(SocialType.KAKAO, " 맛집 탐험가   ")));

        Assertions.assertEquals("USER400-2", exception.getErrorReason().getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @DisplayName("네이버 신규 가입: 앞뒤 공백이 붙은 기존 닉네임은 USER400-2로 거부하고 저장하지 않는다")
    @Test
    void 네이버_가입_앞뒤_공백_기존닉네임_거부() {
        미가입_네이버_계정();
        DB에_기존_닉네임이_있다();

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(가입_요청(SocialType.NAVER, "맛집 탐험가   ")));

        Assertions.assertEquals("USER400-2", exception.getErrorReason().getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @DisplayName("카카오 신규 가입: 새 닉네임은 앞뒤 공백을 뺀 값으로 저장하고 가운데 공백은 그대로 둔다")
    @Test
    void 카카오_가입_닉네임_앞뒤_공백_제거_저장() {
        미가입_카카오_계정();
        DB에_기존_닉네임이_있다();
        저장과_토큰_발급이_된다();

        userService.processUser(가입_요청(SocialType.KAKAO, "  새 닉네임   "));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        Assertions.assertEquals("새 닉네임", captor.getValue().getNickname());
        verify(userRepository).existsByNickname("새 닉네임");
    }

    @DisplayName("네이버 신규 가입: 새 닉네임은 앞뒤 공백을 뺀 값으로 저장하고 가운데 공백은 그대로 둔다")
    @Test
    void 네이버_가입_닉네임_앞뒤_공백_제거_저장() {
        미가입_네이버_계정();
        DB에_기존_닉네임이_있다();
        저장과_토큰_발급이_된다();

        userService.processUser(가입_요청(SocialType.NAVER, "　새  닉네임\t"));

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        Assertions.assertEquals("새  닉네임", captor.getValue().getNickname());
        verify(userRepository).existsByNickname("새  닉네임");
    }

    @DisplayName("신규 가입: 공백만 있는 닉네임은 지금처럼 USER404-1, 중복 조회·저장하지 않는다")
    @ParameterizedTest
    @ValueSource(strings = {"", " ", "   ", "\t 　"})
    void 가입_공백만_닉네임_USER404_1(String nickname) {
        미가입_카카오_계정();

        UserExceptionHandler kakao = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(가입_요청(SocialType.KAKAO, nickname)));
        Assertions.assertEquals("USER404-1", kakao.getErrorReason().getCode());

        미가입_네이버_계정();
        UserExceptionHandler naver = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(가입_요청(SocialType.NAVER, nickname)));
        Assertions.assertEquals("USER404-1", naver.getErrorReason().getCode());

        verify(userRepository, never()).existsByNickname(any());
        verify(userRepository, never()).save(any(User.class));
    }
}
