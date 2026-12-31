package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.domain.enums.WithdrawContents;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverUserInfoDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 회원_테스트 {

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

    @Mock
    private UserWithdrawalCleaner userWithdrawalCleaner;

    private User testUser;

    @BeforeEach
    void setUp() {
        testUser = User.builder()
                .id(1L)
                .nickname("withdrawUser")
                .email("test@example.com")
                .roleName(RoleType.ROLE_USER)
                .profileImage("custom_profile.png")
                .build();
    }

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

    @DisplayName("카카오 기본 프로필인 경우 회원가입 시 CAT 커스텀 이미지로 저장한다")
    @Test
    void 카카오_기본_프로필은_CAT으로_저장한다() {
        // given
        UserRequestDTO.Authentication request = UserRequestDTO.Authentication.builder()
                .socialAccessToken("kakao-token")
                .nickname("kakaoUser")
                .socialType(SocialType.KAKAO)
                .build();

        KakaoUserInfoDTO userInfo = KakaoUserInfoDTO.builder()
                .email("kakao@example.com")
                .profileImageUrl(null)
                .defaultProfileImage(true)
                .build();

        JwtToken jwtToken = JwtToken.builder()
                .accessToken("access")
                .refreshToken("refresh")
                .build();

        given(kakaoService.getUserInfo("kakao-token")).willReturn(userInfo);
        given(userRepository.findByEmail("kakao@example.com")).willReturn(Optional.empty());
        given(userRepository.existsByNickname("kakaoUser")).willReturn(false);
        // 실제 DB처럼 저장할 때 회원 id를 채운다
        given(userRepository.save(any(User.class))).willAnswer(invocation -> {
            User savedUser = invocation.getArgument(0);
            ReflectionTestUtils.setField(savedUser, "id", 1L);
            return savedUser;
        });
        given(jwtTokenProvider.generateToken(any(Long.class), any())).willReturn(jwtToken);
        given(redisTtlProperties.getRefreshTokenDays()).willReturn(7L);

        // when
        userService.processUser(request);

        // then
        verify(userRepository).save(any(User.class));
        verify(userRepository).save(org.mockito.ArgumentMatchers.argThat(savedUser ->
                savedUser.getProfileImage() == null &&
                        savedUser.getCustomImageType() == ImageType.CAT &&
                        "kakao@example.com".equals(savedUser.getEmail())
        ));
    }

    @DisplayName("회원 프로필 사진을 실제 이미지로 변경하면 커스텀 이미지 타입을 비운다")
    @Test
    void 회원_프로필_사진을_실제_이미지로_변경한다() {
        // given
        Long userId = 1L;
        User user = User.builder()
                .nickname("oldNickname")
                .email("user@example.com")
                .provider(SocialType.KAKAO)
                .roleName(RoleType.ROLE_USER)
                .build();
        user.updateProfileImage(null, ImageType.CAT);

        UserRequestDTO.UpdateProfileImage request = UserRequestDTO.UpdateProfileImage.builder()
                .imageSource(ProfileImageType.UPLOADED)
                .build();
        MockMultipartFile image = new MockMultipartFile(
                "image",
                "profile.png",
                "image/png",
                "image".getBytes()
        );

        given(userRepository.findById(userId)).willReturn(Optional.of(user));
        given(fileService.saveProfileImage(image)).willReturn("/api/user/profile-images/profile.png");

        // when
        UserResponseDTO.ProfileImage response = userService.updateProfileImage(userId, request, image);

        // then
        Assertions.assertEquals(ProfileImageType.UPLOADED, response.getImageSource());
        Assertions.assertEquals("/api/user/profile-images/profile.png", response.getProfileImageUrl());
        Assertions.assertNull(response.getCustomImageType());
        Assertions.assertEquals("/api/user/profile-images/profile.png", user.getProfileImage());
        Assertions.assertNull(user.getCustomImageType());
    }

    @DisplayName("회원 프로필 사진을 커스텀 이미지로 변경하면 실제 이미지를 비운다")
    @Test
    void 회원_프로필_사진을_커스텀_이미지로_변경한다() {
        // given
        Long userId = 1L;
        User user = User.builder()
                .nickname("oldNickname")
                .email("user@example.com")
                .provider(SocialType.KAKAO)
                .roleName(RoleType.ROLE_USER)
                .build();
        user.updateProfileImage("https://example.com/profile.png", null);

        UserRequestDTO.UpdateProfileImage request = UserRequestDTO.UpdateProfileImage.builder()
                .imageSource(ProfileImageType.CUSTOM)
                .customImageType(ImageType.CAT)
                .build();

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when
        UserResponseDTO.ProfileImage response = userService.updateProfileImage(userId, request, null);

        // then
        Assertions.assertEquals(ProfileImageType.CUSTOM, response.getImageSource());
        Assertions.assertNull(response.getProfileImageUrl());
        Assertions.assertEquals(ImageType.CAT, response.getCustomImageType());
        Assertions.assertNull(user.getProfileImage());
        Assertions.assertEquals(ImageType.CAT, user.getCustomImageType());
        verify(fileService, never()).saveProfileImage(org.mockito.ArgumentMatchers.any());
    }

    @DisplayName("회원 프로필 사진 변경 시 실제 이미지와 커스텀 이미지를 동시에 요청하면 예외 처리 테스트")
    @Test
    void 회원_프로필_사진_변경_중복_요청_예외_테스트() {
        // given
        Long userId = 1L;
        User user = User.builder()
                .nickname("oldNickname")
                .email("user@example.com")
                .provider(SocialType.KAKAO)
                .roleName(RoleType.ROLE_USER)
                .build();

        UserRequestDTO.UpdateProfileImage request = UserRequestDTO.UpdateProfileImage.builder()
                .imageSource(ProfileImageType.CUSTOM)
                .customImageType(ImageType.CAT)
                .build();
        MockMultipartFile image = new MockMultipartFile(
                "image",
                "profile.png",
                "image/png",
                "image".getBytes()
        );

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.updateProfileImage(userId, request, image);
        });

        Assertions.assertEquals(ErrorStatus.INVALID_PROFILE_IMAGE_REQUEST.getReason().getCode(), exception.getErrorReason().getCode());
    }

    @DisplayName("회원 프로필 사진 변경 시 실제 이미지와 커스텀 이미지가 모두 없으면 예외 처리 테스트")
    @Test
    void 회원_프로필_사진_변경_빈_요청_예외_테스트() {
        // given
        Long userId = 1L;
        User user = User.builder()
                .nickname("oldNickname")
                .email("user@example.com")
                .provider(SocialType.KAKAO)
                .roleName(RoleType.ROLE_USER)
                .build();

        UserRequestDTO.UpdateProfileImage request = UserRequestDTO.UpdateProfileImage.builder()
                .imageSource(ProfileImageType.UPLOADED)
                .build();

        given(userRepository.findById(userId)).willReturn(Optional.of(user));

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.updateProfileImage(userId, request, null);
        });

        Assertions.assertEquals(ErrorStatus.INVALID_PROFILE_IMAGE_REQUEST.getReason().getCode(), exception.getErrorReason().getCode());
    }

    @Test
    @DisplayName("회원 탈퇴 성공 테스트 - 유저 삭제 및 관련 리소스 정리")
    void withdrawSuccess() {
        // given
        Long userId = 1L;
        given(userRepository.findById(userId)).willReturn(Optional.of(testUser));

        // when
        userService.withdraw(userId);

        // then
        // 1. 유저 삭제 호출 확인
        verify(userRepository, times(1)).delete(testUser);

        // 2. 리프레시 토큰 삭제 확인
        verify(redisUtil, times(1)).delete(any(String.class));

        // 3. 프로필 이미지 삭제 호출 확인 (UPLOADED 타입인 경우로 가정)
        verify(fileService, times(1)).deleteProfileImage(any(String.class));

        // 4. 리뷰·마커 작성자 비우기·문의 채팅 정리를 사용자 삭제 전에 부른다 (#212). 선택 값 없는 탈퇴는 KEEP (#227)
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(userWithdrawalCleaner, userRepository);
        inOrder.verify(userWithdrawalCleaner).cleanUp(userId, WithdrawContents.KEEP);
        inOrder.verify(userRepository).delete(testUser);
    }

    // ===== #227 탈퇴 contents 값 =====

    @Test
    @DisplayName("탈퇴 contents가 없음·빈 값·공백이면 KEEP, 대소문자·앞뒤 공백 무관하게 KEEP·DELETE로 정리한다 (#227)")
    void 탈퇴_contents_해석() {
        Long userId = 1L;
        given(userRepository.findById(userId)).willReturn(Optional.of(testUser));

        userService.withdraw(userId, (String) null);
        userService.withdraw(userId, "");
        userService.withdraw(userId, "  ");
        userService.withdraw(userId, " keep ");
        verify(userWithdrawalCleaner, times(4)).cleanUp(userId, WithdrawContents.KEEP);

        userService.withdraw(userId, "Delete");
        userService.withdraw(userId, " DELETE ");
        verify(userWithdrawalCleaner, times(2)).cleanUp(userId, WithdrawContents.DELETE);
    }

    @Test
    @DisplayName("탈퇴 contents가 KEEP·DELETE 밖이면 USER400-6이고 정리·회원 삭제·토큰 삭제를 하나도 하지 않는다 (#227)")
    void 탈퇴_contents_잘못된_값_USER400_6() {
        Long userId = 1L;

        for (String invalid : new String[]{"REMOVE", "keep1", "KEEP,DELETE", "0"}) {
            UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                    () -> userService.withdraw(userId, invalid));
            Assertions.assertEquals("USER400-6", exception.getErrorReason().getCode());
            Assertions.assertEquals("탈퇴 선택 값이 올바르지 않습니다. (KEEP, DELETE)", exception.getErrorReason().getMessage());
        }

        org.mockito.Mockito.verifyNoInteractions(userWithdrawalCleaner, redisUtil, fileService);
        verify(userRepository, never()).delete(any());
    }

    @Test
    @DisplayName("회원 탈퇴 실패 테스트 - 존재하지 않는 유저")
    void withdrawFailUserNotFound() {
        // given
        Long userId = 999L;
        given(userRepository.findById(userId)).willReturn(Optional.empty());

        // when & then
        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class, () -> {
            userService.withdraw(userId);
        });

        Assertions.assertEquals(ErrorStatus.USER_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(userRepository, never()).delete(any());
    }

    // ===== #151 가입되지 않은 회원이 닉네임 없이 로그인하면 USER404-1 =====

    @DisplayName("가입되지 않은 카카오 계정이 닉네임 없이 로그인하면 저장하지 않고 USER404-1을 반환한다")
    @Test
    void 카카오_미가입_닉네임없음_USER404_1() {
        UserRequestDTO.Authentication request = UserRequestDTO.Authentication.builder()
                .socialAccessToken("kakao-token")
                .socialType(SocialType.KAKAO)
                .build();
        given(kakaoService.getUserInfo("kakao-token"))
                .willReturn(KakaoUserInfoDTO.builder().email("new@example.com").defaultProfileImage(true).build());
        given(userRepository.findByEmail("new@example.com")).willReturn(Optional.empty());

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(request));

        Assertions.assertEquals(ErrorStatus.USER_NOT_REGISTERED.getReason().getCode(), exception.getErrorReason().getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @DisplayName("가입되지 않은 네이버 계정이 빈 닉네임으로 로그인하면 USER404-1을 반환한다")
    @Test
    void 네이버_미가입_닉네임없음_USER404_1() {
        UserRequestDTO.Authentication request = UserRequestDTO.Authentication.builder()
                .socialAccessToken("naver-token")
                .nickname("  ")
                .socialType(SocialType.NAVER)
                .build();
        given(naverLoginService.getUserInfo("naver-token"))
                .willReturn(NaverUserInfoDTO.builder().email("new@example.com").build());
        given(userRepository.findByEmail("new@example.com")).willReturn(Optional.empty());

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.processUser(request));

        Assertions.assertEquals(ErrorStatus.USER_NOT_REGISTERED.getReason().getCode(), exception.getErrorReason().getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @DisplayName("이미 가입한 회원은 닉네임 없이도 그대로 로그인된다")
    @Test
    void 기존_회원_닉네임없이_로그인() {
        UserRequestDTO.Authentication request = UserRequestDTO.Authentication.builder()
                .socialAccessToken("kakao-token")
                .socialType(SocialType.KAKAO)
                .build();
        given(kakaoService.getUserInfo("kakao-token"))
                .willReturn(KakaoUserInfoDTO.builder().email("test@example.com").build());
        given(userRepository.findByEmail("test@example.com")).willReturn(Optional.of(testUser));
        given(jwtTokenProvider.generateToken(any(Long.class), any()))
                .willReturn(JwtToken.builder().accessToken("access").refreshToken("refresh").build());
        given(redisTtlProperties.getRefreshTokenDays()).willReturn(7L);

        UserResponseDTO.Authorization response = userService.processUser(request);

        Assertions.assertEquals("access", response.getAccessToken());
        verify(userRepository, never()).save(any(User.class));
    }

    @DisplayName("내 정보 조회 - 커스텀 이미지 사용자는 CUSTOM과 이미지 Enum, 알림 설정을 돌려준다")
    @Test
    void 내_정보_조회_커스텀_이미지() {
        User user = User.builder()
                .id(12L)
                .nickname("맛집탐험가")
                .email("me@example.com")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .isNotificationEnabled(true)
                .build();
        given(userRepository.findById(12L)).willReturn(Optional.of(user));

        UserResponseDTO.MyInfo result = userService.getMyInfo(12L);

        Assertions.assertEquals(12L, result.getUserId());
        Assertions.assertEquals("맛집탐험가", result.getNickname());
        Assertions.assertEquals(ProfileImageType.CUSTOM, result.getProfileImage().getImageSource());
        Assertions.assertEquals(ImageType.CAT, result.getProfileImage().getCustomImageType());
        Assertions.assertNull(result.getProfileImage().getProfileImageUrl());
        Assertions.assertEquals(Boolean.TRUE, result.getIsNotificationEnabled());
    }

    @DisplayName("내 정보 조회 - 업로드 이미지 사용자는 UPLOADED와 저장된 주소를 그대로 돌려준다")
    @Test
    void 내_정보_조회_업로드_이미지() {
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));

        UserResponseDTO.MyInfo result = userService.getMyInfo(1L);

        Assertions.assertEquals(1L, result.getUserId());
        Assertions.assertEquals("withdrawUser", result.getNickname());
        Assertions.assertEquals(ProfileImageType.UPLOADED, result.getProfileImage().getImageSource());
        Assertions.assertEquals("custom_profile.png", result.getProfileImage().getProfileImageUrl());
        Assertions.assertNull(result.getProfileImage().getCustomImageType());
    }

    @DisplayName("내 정보 조회 - 이미지가 없으면 imageSource가 null이다(지도 목록과 같은 규칙)")
    @Test
    void 내_정보_조회_이미지_없음() {
        User user = User.builder()
                .id(3L)
                .nickname("noImage")
                .email("noimage@example.com")
                .roleName(RoleType.ROLE_USER)
                .build();
        given(userRepository.findById(3L)).willReturn(Optional.of(user));

        UserResponseDTO.MyInfo result = userService.getMyInfo(3L);

        Assertions.assertNull(result.getProfileImage().getImageSource());
        Assertions.assertNull(result.getProfileImage().getProfileImageUrl());
        Assertions.assertNull(result.getProfileImage().getCustomImageType());
    }

    @DisplayName("내 정보 조회 - 알림 설정을 바꾼 적 없는 사용자는 isNotificationEnabled=false")
    @Test
    void 내_정보_조회_알림_꺼짐_기본값() {
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));

        UserResponseDTO.MyInfo result = userService.getMyInfo(1L);

        Assertions.assertEquals(Boolean.FALSE, result.getIsNotificationEnabled());
    }

    @DisplayName("내 정보 조회 - 없거나 탈퇴한 사용자면 USER400-1")
    @Test
    void 내_정보_조회_없는_사용자_USER400_1() {
        given(userRepository.findById(999L)).willReturn(Optional.empty());

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> userService.getMyInfo(999L));

        Assertions.assertEquals(ErrorStatus.USER_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        Assertions.assertEquals("USER400-1", exception.getErrorReason().getCode());
    }
}
