package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.jwt.JwtToken;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisTtlProperties;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.config.crypto.RSAKeyManager;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverUserInfoDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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

    private final RedisUtil redisUtil;
    private final RSAKeyManager rsaKeyManager;

    private final JwtTokenProvider jwtTokenProvider;
    private final RedisTtlProperties redisTtlProperties;


//    public UserResponseDTO.Authorization processUser(UserRequestDTO.Authorization requestDto)   {
//        // 1. 세션 ID로 RSA 개인키 조회
//        PrivateKey privateKey = rsaKeyManager.getPrivateKey(requestDto.getSessionId());
//        log.info("RSA 개인키: {}", privateKey);
//
//        // 2. RSA 개인키로 AES 키 복호화
//        String aesKey = CryptoUtil.decryptAESKey(requestDto.getEncryptedAes(), privateKey);
//        log.info("복호화된 AES키: {}", aesKey);
//
//        // 3. AES 키로 소셜 access token 복호화
//        String socialAccessToken = CryptoUtil.decryptSocialAccessToken(requestDto.getEncryptedToken(), aesKey);
//        log.info("복호화된 소셜 액세스 토큰: {}", socialAccessToken);
//
//        KakaoUserInfoDTO userInfo = kakaoService.getUserInfo(socialAccessToken);
//
//        Optional<User> optionalUser = userRepository.findByEmail(userInfo.getEmail());
//
//        User user;
//        List<UserAuthority> authorities = new ArrayList<>();
//
//        //유저가 존재하지 않으면 회원가입
//        if(!optionalUser.isPresent()) {
//
//            //새로운 유저 생성
//            user = User.builder()
//                    .nickname(userInfo.getNickname())
//                    .email(userInfo.getEmail())
//                    .profile_image(userInfo.getPicture())
//                    .provider(SocialType.KAKAO)
//                    .activated(true)
//                    .build();
//
//            Authority authority = authorityRepository.findByRoleName(RoleType.ROLE_USER)
//                    .orElseThrow(() -> new AuthorityExceptionHandler(ErrorStatus.AUTHORITY_NOT_EXISTS));
//
//            //USER 권한 추가
//            user.addAuthority(authority);
//
//            userRepository.save(user);
//                log.info("회원가입 성공 - userId: {}, email: {}, nickname: {}", user.getId(), user.getEmail(), user.getNickname());
//        }else{
//            user = optionalUser.get();
//        }
//
//        //해당 유저가 보유하고 있는 서비스 접근 권한 가져오기
//        authorities = user.getUserAuthorities();
//
//        List<String> roles = authorities.stream()
//                .map(ua -> ua.getAuthority().getRoleName().name()) // RoleType enum → String
//                .collect(Collectors.toList());
//
//        //맛잇다 서비스 토큰 발급
//        JwtToken jwtToken = jwtTokenProvider.generateToken(user.getId(), roles);
//
//        //Redis refresh token 저장
//        String redisKey = RedisKeyPrefix.REFRESH_TOKEN.with(user.getId().toString());
//        redisUtil.set(redisKey, jwtToken.getRefreshToken(), 7L, TimeUnit.DAYS);
//
//        return UserResponseDTO.Authorization.builder()
//                    .accessToken(jwtToken.getAccessToken())
//                    .refreshToken(jwtToken.getRefreshToken())
//                    .accessTokenExpireAt(jwtToken.getAccessTokenExpireAt())
//                    .refreshTokenExpireAt(jwtToken.getRefreshTokenExpireAt())
//                    .build();
//    }

    @Transactional
    public UserResponseDTO.Authorization processUser(UserRequestDTO.AuthenticationStubDTO requestDto) {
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

    private User processKakaoUser(UserRequestDTO.AuthenticationStubDTO requestDto) {
        KakaoUserInfoDTO userInfo = kakaoService.getUserInfo(requestDto.getSocialAccessToken());
        Optional<User> optionalUser = userRepository.findByEmail(userInfo.getEmail());

        // 유저가 존재하지 않는 경우 회원가입
        if (!optionalUser.isPresent()) {
            if (userRepository.existsByNickname(requestDto.getNickname())) {
                throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
            }

            User newUser = User.builder()
                    .nickname(requestDto.getNickname())
                    .email(userInfo.getEmail())
                    .profileImage(userInfo.getPicture())
                    .provider(SocialType.KAKAO)
                    .roleName(RoleType.ROLE_USER)
                    .build();

            userRepository.save(newUser);
            log.info("카카오 회원가입 성공 - userId: {}, email: {}, nickname: {}",
                    newUser.getId(), newUser.getEmail(), newUser.getNickname());
            return newUser;
        } else {
            return optionalUser.get();
        }
    }

    private User processNaverUser(UserRequestDTO.AuthenticationStubDTO requestDto) {
        NaverUserInfoDTO userInfo = naverLoginService.getUserInfo(requestDto.getSocialAccessToken()); // 변경된 서비스 호출
        Optional<User> optionalUser = userRepository.findByEmail(userInfo.getEmail());

        // 유저가 존재하지 않는 경우 회원가입
        if (!optionalUser.isPresent()) {
            if (userRepository.existsByNickname(requestDto.getNickname())) {
                throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
            }

            User newUser = User.builder()
                    .nickname(requestDto.getNickname())
                    .email(userInfo.getEmail())
                    .profileImage(userInfo.getProfileImage())
                    .provider(SocialType.NAVER)
                    .roleName(RoleType.ROLE_USER)
                    .build();

            userRepository.save(newUser);
            log.info("네이버 회원가입 성공 - userId: {}, email: {}, nickname: {}",
                    newUser.getId(), newUser.getEmail(), newUser.getNickname());
            return newUser;
        } else {
            return optionalUser.get();
        }
    }


    public void verifyNickname(String nickname){
        if(userRepository.existsByNickname(nickname)){
            throw new UserExceptionHandler(ErrorStatus.NICKNAME_ALREADY_EXISTS);
        }
    }

    public UserResponseDTO.Search searchUsers(String nickname){
        if (nickname == null || nickname.trim().isEmpty()) { //nickname이 null이거나 아예 비어있는지 확인
            log.info("전달된 nickname 파라미터가 null이거나 비어있음: {}", nickname);
            throw new UserExceptionHandler(ErrorStatus.INVALID_SEARCH_KEYWORD);
        }

        List<User> users = userRepository.searchByNickname(nickname);

        if(users.isEmpty()){
            log.info("닉네임 검색 결과 없음: {}", nickname);
            throw new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS);
        }

        List<UserResponseDTO.Search.SearchUserInfo> userInfoList = users.stream()
                .map(user -> UserResponseDTO.Search.SearchUserInfo.builder()
                        .id(user.getId())
                        .nickname(user.getNickname())
                        .profileImage(user.getProfileImage())
                        .build())
                .collect(Collectors.toList());

        return UserResponseDTO.Search.builder()
                .userInfoList(userInfoList)
                .build();
    }
}