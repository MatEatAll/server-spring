package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.redis.RedisUtil;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "admin.test-token.enabled=true",
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("테스트 토큰 발급 API - 권한 검사 포함")
class AdminTestTokenApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private RedisUtil redisUtil;

    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        admin = userRepository.save(newUser(RoleType.ROLE_ADMIN));
        member = userRepository.save(newUser(RoleType.ROLE_USER));
    }

    @Test
    @DisplayName("관리자 토큰이면 지정한 유저의 토큰을 발급하고 refresh token을 Redis에 저장한다")
    void adminGetsTokenForUser() throws Exception {
        String body = mockMvc.perform(request(member.getId()).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        String accessToken = JsonPath.read(body, "$.result.accessToken");
        String refreshToken = JsonPath.read(body, "$.result.refreshToken");
        Authentication authentication = jwtTokenProvider.getAuthentication(accessToken);
        assertThat(authentication.getName()).isEqualTo(member.getId().toString());
        assertThat(authentication.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
        assertThat(redisUtil.get(RedisKeyPrefix.REFRESH_TOKEN.with(member.getId().toString()))).isEqualTo(refreshToken);
    }

    @Test
    @DisplayName("토큰 없이 호출하면 401")
    void anonymousIsRejected() throws Exception {
        mockMvc.perform(request(member.getId())).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("일반 유저 토큰으로 호출하면 403")
    void normalUserIsForbidden() throws Exception {
        mockMvc.perform(request(admin.getId()).header("Authorization", bearer(member)))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("없는 유저 ID면 USER400-1 에러 응답")
    void unknownUserIsRejected() throws Exception {
        mockMvc.perform(request(Long.MAX_VALUE).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-1"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    private MockHttpServletRequestBuilder request(Long userId) {
        return post("/admin/test-token")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"userId\":" + userId + "}");
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name())).getAccessToken();
    }

    private User newUser(RoleType role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return User.builder()
                .nickname("tt-" + suffix)
                .email("tt-" + suffix + "@test.local")
                .roleName(role)
                .build();
    }
}
