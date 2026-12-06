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

    // ---- #132: 토큰 없이 허용된 경로(/api/map/**, /api/markers/**)와 로그인 필요 API의 401 ----

    private static final String MAP_LIST_API = "/api/map";                       // 로그인 필요(토큰 없으면 USER400-4)
    private static final String PUBLIC_MARKER_API = "/api/markers/map/999999/duplicate-check"; // 로그인 없이 쓰는 조회

    @Test
    @DisplayName("#132 토큰 없이 허용된 경로도 형식이 잘못된 토큰이면 401 TOKEN401-3")
    void permitAllPathRejectsMalformedToken() throws Exception {
        mockMvc.perform(get(MAP_LIST_API).header("Authorization", "Bearer invalid.token.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TOKEN401-3"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    @DisplayName("#132 토큰 없이 허용된 경로도 다른 키로 서명된 토큰이면 401 TOKEN401-3")
    void permitAllPathRejectsForgedToken() throws Exception {
        String forged = Jwts.builder()
                .setSubject("1")
                .claim("auth", "ROLE_USER")
                .setExpiration(new Date(System.currentTimeMillis() + 60_000))
                .signWith(Keys.secretKeyFor(SignatureAlgorithm.HS512), SignatureAlgorithm.HS512)
                .compact();

        mockMvc.perform(get(PUBLIC_MARKER_API).param("roadAddress", "서울시 어딘가")
                        .header("Authorization", "Bearer " + forged))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TOKEN401-3"));
    }

    @Test
    @DisplayName("#132 토큰 없이 허용된 경로도 만료된 토큰이면 401 TOKEN401-2")
    void permitAllPathRejectsExpiredToken() throws Exception {
        mockMvc.perform(get(MAP_LIST_API).header("Authorization", "Bearer " + buildExpiredToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TOKEN401-2"));

        mockMvc.perform(get(PUBLIC_MARKER_API).param("roadAddress", "서울시 어딘가")
                        .header("Authorization", "Bearer " + buildExpiredToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-2"));
    }

    @Test
    @DisplayName("#132 로그인이 필요한 API에 토큰 없이 요청하면 401, 본문 code는 USER400-4 그대로")
    void loginRequiredApiWithoutTokenIs401WithSameCode() throws Exception {
        mockMvc.perform(get(MAP_LIST_API))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-4"))
                .andExpect(jsonPath("$.message").value("인증되지 않은 유저입니다."));
    }

    @Test
    @DisplayName("#132 로그인 없이 쓰는 조회 API는 토큰이 없으면 지금처럼 200")
    void publicApiWithoutTokenUnchanged() throws Exception {
        mockMvc.perform(get(PUBLIC_MARKER_API).param("roadAddress", "서울시 어딘가"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result").value(false));
    }

    @Test
    @DisplayName("#132 토큰 없이 허용된 경로도 유효한 토큰이면 인증을 통과한다")
    void permitAllPathAcceptsValidToken() throws Exception {
        String token = jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken();
        int code = mockMvc.perform(get(MAP_LIST_API).header("Authorization", "Bearer " + token))
                .andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(code).isNotIn(401, 403, 500);
    }

    @Test
    @DisplayName("#132 만료된 액세스 토큰이 헤더에 있어도 토큰 재발급은 막히지 않는다")
    void refreshNotBlockedByExpiredAccessTokenHeader() throws Exception {
        mockMvc.perform(post("/api/token/refresh")
                        .header("Authorization", "Bearer " + buildExpiredToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + buildExpiredToken() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TOKEN400-1"));
    }

    @Test
    @DisplayName("#132 만료된 토큰이 헤더에 있어도 닉네임 중복 확인(회원가입)은 그대로 동작한다")
    void signupPathNotBlockedByExpiredToken() throws Exception {
        mockMvc.perform(get("/api/user/verification").param("nickname", "issue132-unused-nickname")
                        .header("Authorization", "Bearer " + buildExpiredToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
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
