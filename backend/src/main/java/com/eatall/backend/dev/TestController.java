package com.eatall.backend.dev;

import com.eatall.backend.config.crypto.CryptoUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.KakaoService;
import com.eatall.backend.service.TokenService;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.tokendto.TokenResponseDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Test", description = "테스트용 API")
@Profile({"local", "test"})
@RestController
@RequestMapping("/dev/user")
@RequiredArgsConstructor
public class TestController {
    private final TokenService tokenService;
    private final KakaoService kakaoService;

    private final UserService userService;
    private final UserRepository userRepository;
    @Value("${social.kakao.access-token}")
    private String socialAccessToken;

    @Operation(summary = "회원가입(테스트용)",
            description = "클라이언트 암호화 과정을 서버에서 일부 대행하여 회원가입 로직을 테스트합니다. 운영 환경에서는 비활성화됩니다."
    )
    @PostMapping("/signup-test")
    public UserResponseDTO.SignUp signUpTest(@RequestParam String nickname) throws Exception {
        // 1. 공개키 발급
        TokenResponseDTO.PublicKeyResponseDTO keyResponse = tokenService.issuePublicKey();

        String publicKey = keyResponse.getPublicKey();
        String sessionId = keyResponse.getSessionId();

        // 2. AES 키 생성
        String aesKey = CryptoUtil.generateBase64AESKey();

        // 3. AES 키를 공개키로 암호화
        String encryptedAes = CryptoUtil.encryptWithRSA(aesKey, publicKey);

        // 4. 소셜 토큰을 AES 키로 암호화
        String encryptedToken = CryptoUtil.encryptWithAES(socialAccessToken, aesKey);

        // 5. 회원가입 요청 DTO 생성 → UserService 호출
        UserRequestDTO.SignUp requestDto = UserRequestDTO.SignUp.builder()
                .encryptedAes(encryptedAes)
                .encryptedToken(encryptedToken)
                .nickname(nickname)
                .sessionId(sessionId)
                .social_platform(SocialType.KAKAO)
                .build();

        return userService.signUp(requestDto);
    }
}
