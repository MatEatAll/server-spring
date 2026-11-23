package com.eatall.backend.config.jwt;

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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Date;
import java.util.List;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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
@DisplayName("잘못되거나 만료된 토큰은 500이 아니라 401")
class InvalidTokenApiTest {

    private static final String PROTECTED_API = "/api/reviews";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Value("${jwt.secret}")
    private String secret;

    @Test
    @DisplayName("형식이 잘못된 토큰이면 401 TOKEN401-3")
    void malformedToken() throws Exception {
        mockMvc.perform(get(PROTECTED_API).header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-3"));
    }

    @Test
    @DisplayName("다른 키로 서명된 토큰이면 401 TOKEN401-3")
    void wrongSignature() throws Exception {
        String forged = Jwts.builder()
                .setSubject("1")
                .claim("auth", "ROLE_ADMIN")
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.secretKeyFor(SignatureAlgorithm.HS512), SignatureAlgorithm.HS512)
                .compact();

        mockMvc.perform(get(PROTECTED_API).header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-3"));
    }

    @Test
    @DisplayName("만료된 토큰이면 401 TOKEN401-2")
    void expiredToken() throws Exception {
        mockMvc.perform(get(PROTECTED_API).header("Authorization", "Bearer " + buildExpiredToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-2"));
    }

    @Test
    @DisplayName("유효한 토큰이면 인증을 통과한다")
    void validTokenPassesAuthentication() throws Exception {
        String token = jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken();
        int code = mockMvc.perform(get(PROTECTED_API).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(code).isNotIn(401, 403, 500);
    }

    @Test
    @DisplayName("인증이 필요 없는 API는 잘못된 토큰이 와도 그대로 동작한다")
    void publicApiIgnoresBadToken() throws Exception {
        mockMvc.perform(get("/api/test").header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("만료된 refresh token으로 재발급하면 TOKEN400-1")
    void refreshWithExpiredToken() throws Exception {
        mockMvc.perform(post("/api/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + buildExpiredToken() + "\"}"))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TOKEN400-1"));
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
