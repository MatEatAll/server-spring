package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Date;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("내 정보 조회 API (GET /api/user/me)")
class UserMeApiTest {

    private static final String ME_API = "/api/user/me";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Value("${jwt.secret}")
    private String secret;

    @Test
    @DisplayName("토큰 없이 호출하면 401 COMMON401")
    void noTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(ME_API))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    @DisplayName("만료된 토큰이면 401 TOKEN401-2")
    void expiredTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(ME_API).header("Authorization", "Bearer " + buildExpiredToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-2"));
    }

    @Test
    @DisplayName("유효한 토큰이지만 없는(탈퇴한) 사용자면 200 + USER400-1")
    void unknownUserReturnsUserNotExists() throws Exception {
        String token = jwtTokenProvider.generateToken(Long.MAX_VALUE, List.of("ROLE_USER")).getAccessToken();

        mockMvc.perform(get(ME_API).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-1"));
    }

    @Test
    @DisplayName("로그인한 사용자의 아이디·닉네임·프로필·알림 설정을 주고, 이메일·FCM 토큰·소셜 종류·역할은 주지 않는다")
    void returnsMyInfo() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .nickname("me-" + suffix)
                .email("me-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .isNotificationEnabled(true)
                .build());
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();

        mockMvc.perform(get(ME_API).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.userId").value(user.getId()))
                .andExpect(jsonPath("$.result.nickname").value("me-" + suffix))
                .andExpect(jsonPath("$.result.profileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.profileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.profileImage.profileImageUrl").isEmpty())
                .andExpect(jsonPath("$.result.isNotificationEnabled").value(true))
                .andExpect(jsonPath("$.result.email").doesNotExist())
                .andExpect(jsonPath("$.result.fcmToken").doesNotExist())
                .andExpect(jsonPath("$.result.provider").doesNotExist())
                .andExpect(jsonPath("$.result.roleName").doesNotExist());
    }

    private String buildExpiredToken() {
        return Jwts.builder()
                .setSubject("1")
                .claim("auth", "ROLE_USER")
                .setExpiration(new Date(System.currentTimeMillis() - 60_000))
                .signWith(Keys.hmacShaKeyFor(Decoders.BASE64.decode(secret)), SignatureAlgorithm.HS512)
                .compact();
    }
}
