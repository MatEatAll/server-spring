package com.eatall.backend.service;

import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.tokendto.TokenResponseDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static com.eatall.backend.config.crypto.CryptoUtil.*;


@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserServiceTest {

    @Autowired
    private TokenService tokenService;

    @Autowired
    private UserService userService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RedisUtil redisUtil;

    @Value("${social.kakao.access-token}")
    private String socialAccessToken;

    @DisplayName("카카오 소셜 로그인 기반 회원가입")
    @Test
    void 카카오_연동_회원가입_테스트() throws Exception {
        //given
        TokenResponseDTO.PublicKeyResponseDTO publicKeyResponseDto = tokenService.issuePublicKey(); // 1. 서버로부터 공개키 발급
        String publicKey = publicKeyResponseDto.getPublicKey();
        String sessionId = publicKeyResponseDto.getSessionId();

        String aesKey = generateBase64AESKey();// 2. AES 키 생성(클라이언트)

        String encryptedAes = encryptWithRSA(aesKey, publicKey);// 3. AES 키를 공개키로 암호화(클라이언트)

        String encryptedToken = encryptWithAES(socialAccessToken, aesKey);// 4. 소셜 토큰을 AES 키로 암호화(클라이언트)

        String nickname = "test-user-" + UUID.randomUUID().toString().substring(0, 8); //테스트 유저 생성
//        UserRequestDTO.SignUp requestDto = UserRequestDTO.SignUp.builder()// 5. 회원가입 요청 DTO 생성
//                .encryptedAes(encryptedAes)
//                .encryptedToken(encryptedToken)
//                .nickname(nickname)
//                .sessionId(sessionId)
//                .social_platform(SocialType.KAKAO)
//                .build();
//
//        //when
//        UserResponseDTO.SignUp signUpResponseDto = userService.signUp(requestDto); //암호화 된 AES키, 소셜 토큰 복호화 및 카카오 연동 후 유저 가입 처리
//
//        //then
//        Assertions.assertNotNull(signUpResponseDto.getAccessToken(), "accessToken이 null입니다");
//        Assertions.assertNotNull(signUpResponseDto.getRefreshToken(), "refreshToken이 null입니다");

        String redisKey = RedisKeyPrefix.RSA_PRIVATE.with(sessionId);
        String savedPrivateKey = redisUtil.get(redisKey);
        Assertions.assertNotNull(savedPrivateKey, "Redis에 개인키가 저장되지 않았습니다");

        User savedUser = userRepository.findByNickname(nickname)
                .orElseThrow(() -> new RuntimeException("유저 저장 실패"));

        Assertions.assertEquals(nickname, savedUser.getNickname());
        Assertions.assertEquals(SocialType.KAKAO, savedUser.getProvider());
        Assertions.assertNotNull(savedUser.getEmail());
    }
}