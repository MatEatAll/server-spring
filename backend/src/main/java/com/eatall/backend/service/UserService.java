package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.crypto.RSAKeyManager;
import com.eatall.backend.converter.UserConverter;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.domain.enums.WithdrawContents;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverUserInfoDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {
    private final KakaoService kakaoService;
    private final NaverLoginService naverLoginService;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final UserWithdrawalCleaner userWithdrawalCleaner;

    private final RedisUtil redisUtil;
    private final RSAKeyManager rsaKeyManager;

    private final JwtTokenProvider jwtTokenProvider;
    private final RedisTtlProperties redisTtlProperties;

    @Transactional
    public UserResponseDTO.Authorization processUser(UserRequestDTO.Authentication requestDto) {
        User user;

        // 소셜 타입에 따른 분기 처리
        switch (requestDto.getSocialType()) {
            case KAKAO:
                user = processKakaoUser(requestDto);
                break;
            case NAVER:
                user = processNaverUser(requestDto);
                break;
            default:
                throw new UserExceptionHandler(ErrorStatus.UNSUPPORTED_SOCIAL_TYPE);
        }

        // 공통 JWT 토큰 발급 로직
        JwtToken jwtToken = jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name()));

        // Redis refresh token 저장
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(user.getId().toString());
        long ttl = redisTtlProperties.getRefreshTokenDays();
        redisUtil.set(redisKey, jwtToken.getRefreshToken(), ttl, TimeUnit.DAYS);

        log.debug("redis에 토큰 저장 성공");
        return UserResponseDTO.Authorization.builder()
                .accessToken(jwtToken.getAccessToken())
                .refreshToken(jwtToken.getRefreshToken())
                .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
                .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
                .build();
    }

    private User processKakaoUser(UserRequestDTO.Authentication requestDto) {
        KakaoUserInfoDTO userInfo = kakaoService.getUserInfo(requestDto.getSocialAccessToken());
        Optional<User> optionalUser = userRepository.findByEmail(userInfo.getEmail());

        if (!optionalUser.isPresent()) {
            // 신규 회원인데 닉네임이 없으면 가입을 시도하지 않고 정해진 코드로 알린다 (#151)
            validateNicknameForSignUp(requestDto.getNickname());
            // 앞뒤 공백을 뺀 값으로 중복 확인·저장한다 (#179)
            String nickname = normalizeNickname(requestDto.getNickname());

            if (userRepository.existsByNickname(nickname)) {
                throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
            }

            // 기본 카카오 프로필 여부에 따라 교차해서 null 지정
            String profileImageUrl = userInfo.isDefaultProfileImage() ? null : userInfo.getProfileImageUrl();
            ImageType customImageType = userInfo.isDefaultProfileImage() ? ImageType.CAT : null;

            User newUser = User.builder()
                    .nickname(nickname)
                    .email(userInfo.getEmail())
                    .profileImage(profileImageUrl)
                    .customImageType(customImageType)
                    .provider(SocialType.KAKAO)
                    .roleName(RoleType.ROLE_USER)
                    .build();

            userRepository.save(newUser);
            log.info("카카오 회원가입 성공 - userId: {}", newUser.getId());
            return newUser;
        } else {
            return optionalUser.get();
        }
    }

    private User processNaverUser(UserRequestDTO.Authentication requestDto) {
        NaverUserInfoDTO userInfo = naverLoginService.getUserInfo(requestDto.getSocialAccessToken());
        Optional<User> optionalUser = userRepository.findByEmail(userInfo.getEmail());

        if (!optionalUser.isPresent()) {
            // 신규 회원인데 닉네임이 없으면 가입을 시도하지 않고 정해진 코드로 알린다 (#151)
            validateNicknameForSignUp(requestDto.getNickname());
            // 앞뒤 공백을 뺀 값으로 중복 확인·저장한다 (#179)
            String nickname = normalizeNickname(requestDto.getNickname());

            if (userRepository.existsByNickname(nickname)) {
                throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
            }

            User newUser = User.builder()
                    .nickname(nickname)
                    .email(userInfo.getEmail())
                    .profileImage(userInfo.getProfileImage())
                    .provider(SocialType.NAVER)
                    .roleName(RoleType.ROLE_USER)
                    .build();

            userRepository.save(newUser);
            log.info("네이버 회원가입 성공 - userId: {}", newUser.getId());
            return newUser;
        } else {
            return optionalUser.get();
        }
    }

    /**
     * 가입되지 않은 소셜 계정은 닉네임이 있어야 회원가입할 수 있다.
     * 앱은 USER404-1을 받으면 닉네임 입력(회원가입) 화면으로 이동한다.
     */
    private void validateNicknameForSignUp(String nickname) {
        if (nickname == null || nickname.isBlank()) {
            throw new UserExceptionHandler(ErrorStatus.USER_NOT_REGISTERED);
        }
    }

    /**
     * 닉네임 비교·저장용 값: 앞뒤 공백(전각 공백·탭 포함)만 빼고 가운데 공백은 그대로 둔다 (#179).
     * 공백 기준은 가입 검증의 {@link String#isBlank()}와 같은 {@link Character#isWhitespace(int)}.
     */
    private String normalizeNickname(String nickname) {
        return nickname == null ? null : nickname.strip();
    }

    public void verifyNickname(String nickname) {
        if (userRepository.existsByNickname(normalizeNickname(nickname))) {
            throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
        }
    }

    @Transactional
    public UserResponseDTO.ProfileImage updateProfileImage(
            Long userId,
            UserRequestDTO.UpdateProfileImage requestDto,
            MultipartFile image) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        validateProfileImageRequest(requestDto, image);

        switch (requestDto.getImageSource()) {
            case CUSTOM -> {
                fileService.deleteProfileImage(user.getProfileImage());
                user.updateProfileImage(null, requestDto.getCustomImageType());
            }
            case UPLOADED -> {
                String profileImageUrl = fileService.saveProfileImage(image);
                fileService.deleteProfileImage(user.getProfileImage());
                user.updateProfileImage(profileImageUrl, null);
            }
        }
        log.info("프로필 사진 변경 완료 - userId: {}", userId);

        return UserConverter.toProfileImage(user);
    }

    private void validateProfileImageRequest(UserRequestDTO.UpdateProfileImage requestDto, MultipartFile image) {
        if (requestDto.getImageSource() == null) {
            throw new UserExceptionHandler(ErrorStatus.INVALID_PROFILE_IMAGE_REQUEST);
        }

        boolean hasImage = image != null && !image.isEmpty();

        switch (requestDto.getImageSource()) {
            case CUSTOM -> { // 커스텀 타입이 null이거나 업로드 이미지가 있는 경우 에러
                if (requestDto.getCustomImageType() == null || hasImage) {
                    throw new UserExceptionHandler(ErrorStatus.INVALID_PROFILE_IMAGE_REQUEST);
                }
            }
            case UPLOADED -> { // 업로드 이미지가 없거나 커스텀 타입이 존재하는 경우 에러
                if (!hasImage || requestDto.getCustomImageType() != null) {
                    throw new UserExceptionHandler(ErrorStatus.INVALID_PROFILE_IMAGE_REQUEST);
                }
            }
        }
    }

    public UserResponseDTO.Search searchUsers(String nickname) {
        if (nickname == null || nickname.trim().isEmpty()) {
            log.info("전달된 nickname 파라미터가 null이거나 비어있음: {}", nickname);
            throw new UserExceptionHandler(ErrorStatus.INVALID_SEARCH_KEYWORD);
        }

        List<User> users = userRepository.searchByNickname(nickname);

        if (users.isEmpty()) {
            log.info("닉네임 검색 결과 없음: {}", nickname);
            throw new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS);
        }

        List<UserResponseDTO.Search.SearchUserInfo> userInfoList = users.stream()
                .map(user -> UserResponseDTO.Search.SearchUserInfo.builder()
                        .id(user.getId())
                        .nickname(user.getNickname())
                        .profileImage(UserConverter.toProfileImageInfo(user))
                        .build())
                .collect(Collectors.toList());

        return UserResponseDTO.Search.builder()
                .userInfoList(userInfoList)
                .build();
    }

    @Transactional(readOnly = true)
    public UserResponseDTO.MyInfo getMyInfo(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        return UserConverter.toMyInfo(user);
    }

    @Transactional
    public void updateFcmToken(Long userId, String fcmToken) {
        if (fcmToken == null || fcmToken.isBlank()) {
            return;
        }

        // 1. 이미 이 토큰을 가진 다른 유저가 있다면 토큰을 비워줌 (Unique 제약 방지)
        userRepository.findByFcmToken(fcmToken)
                .ifPresent(otherUser -> {
                    if (!otherUser.getId().equals(userId)) {
                        otherUser.updateFcmToken(null);
                        log.info("기존 FCM 토큰 소유자({})로부터 토큰 회수 완료", otherUser.getId());
                    }
                });

        // 2. 현재 유저의 토큰 업데이트
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        if (!java.util.Objects.equals(fcmToken, user.getFcmToken())) {
            user.updateFcmToken(fcmToken);
            log.info("FCM 토큰 업데이트 완료 - userId: {}", userId);
        }
    }

    @Transactional
    public void clearFcmToken(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        if (user.getFcmToken() != null) {
            user.clearFcmToken();
            log.info("FCM 토큰 삭제 완료 - userId: {}", userId);
        }
    }

    @Transactional
    public void updateNotificationSetting(Long userId, Boolean enabled) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
        
        if (enabled != null && !enabled.equals(user.getIsNotificationEnabled())) {
            user.updateNotificationSetting(enabled);
            log.info("알림 수신 설정 변경 - userId: {}, enabled: {}", userId, enabled);
        }
    }

    @Transactional(readOnly = true)
    public UserResponseDTO.ContentCounts getMyContentCounts(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS);
        }
        return userWithdrawalCleaner.countContents(userId);
    }

    /** 선택 값 없는 탈퇴 = KEEP (1단계 동작) */
    @Transactional
    public void withdraw(Long userId) {
        withdraw(userId, WithdrawContents.KEEP);
    }

    /**
     * 탈퇴 (#227). contents는 요청 쿼리 값 그대로: 없음·빈 값이면 KEEP, KEEP·DELETE 밖이면 아무것도 하지 않고 USER400-6.
     */
    @Transactional
    public void withdraw(Long userId, String contents) {
        withdraw(userId, WithdrawContents.parse(contents));
    }

    @Transactional
    public void withdraw(Long userId, WithdrawContents contents) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        // 프로필 사진 주소. 우리 서버가 저장한 파일인지는 FileService.deleteProfileImage가
        // file.profile-upload.base-url 접두어로 판단한다(프로필 수정과 같은 기준, #212).
        // 카카오·네이버 등 외부 주소는 거기서 걸러져 아무 파일도 지우지 않는다.
        String profileImage = user.getProfileImage();

        // 혼자 쓰던 지도 삭제, contents=DELETE면 내 리뷰·빈 마커 삭제(#227), 남은 리뷰·마커는 작성자 없이 남기고 문의 채팅은 지운다(#212).
        // users 삭제 전에 해야 외래 키에 걸리지 않는다.
        userWithdrawalCleaner.cleanUp(userId, contents);

        // Redis 리프레시 토큰 삭제
        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(userId.toString());
        redisUtil.delete(redisKey);

        // 사용자 삭제 (JPA Cascade에 의해 MapParticipation, MapInvitation, Notification 자동 삭제)
        userRepository.delete(user);

        // 트랜잭션이 성공적으로 커밋된 후에 물리 파일 삭제 수행 (롤백되면 지우지 않음)
        if (profileImage != null) {
            deleteProfileImageAfterCommit(userId, profileImage, "회원 탈퇴");
        }

        log.info("회원 탈퇴 처리 완료 (DB 삭제) - userId: {}", userId);
    }

    /**
     * 커밋 뒤 프로필 사진 파일을 지운다. 트랜잭션 동기화가 없으면(단위 테스트 등) 바로 지운다
     * (MapService.deleteThumbnailFilesAfterTransaction과 같은 방식).
     */
    private void deleteProfileImageAfterCommit(Long userId, String profileImage, String reason) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteProfileImageFile(userId, profileImage, reason);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                deleteProfileImageFile(userId, profileImage, reason);
            }
        });
    }

    private void deleteProfileImageFile(Long userId, String profileImage, String reason) {
        try {
            if (fileService.deleteProfileImage(profileImage)) {
                log.info("{} 후 프로필 이미지 물리 삭제 완료 - userId: {}, file: {}", reason, userId, profileImage);
            }
        } catch (Exception e) {
            log.warn("{} 후 프로필 이미지 물리 삭제 실패 - userId: {}, error: {}", reason, userId, e.getMessage());
        }
    }

    /**
     * 관리자 신고 처리(#204 사용자 REMOVE_PICTURES): 프로필 사진을 기본 그림(CAT)으로 되돌린다. 닉네임은 그대로.
     * 올린 사진 주소는 비우고, 이 서버가 저장한 파일이면 커밋 뒤 지운다(카카오·네이버 주소는 FileService가 걸러 안 지움).
     * 권한 검사 없음(관리자 확인은 부르는 쪽 AdminReportService).
     * @return 올린 사진 주소가 있었으면 true
     */
    @Transactional
    public boolean resetProfileImageByModerator(User user) {
        String oldImage = user.getProfileImage();
        user.updateProfileImage(null, ImageType.CAT);
        if (oldImage == null) {
            return false;
        }
        deleteProfileImageAfterCommit(user.getId(), oldImage, "신고 처리");
        log.info("신고 처리로 프로필 사진을 기본 그림으로 변경 - userId: {}", user.getId());
        return true;
    }
}
