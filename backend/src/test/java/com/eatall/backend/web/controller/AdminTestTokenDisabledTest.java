package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("테스트 토큰 발급 API - 설정이 꺼져 있으면 없음")
class AdminTestTokenDisabledTest {

    @Autowired
    private ApplicationContext context;
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @Test
    @DisplayName("admin.test-token.enabled가 없으면 컨트롤러가 등록되지 않고 관리자 토큰으로도 발급되지 않는다")
    void notAvailableByDefault() throws Exception {
        assertThat(context.getBeanNamesForType(AdminTestTokenController.class)).isEmpty();

        String adminToken = jwtTokenProvider.generateToken(1L, List.of("ROLE_ADMIN")).getAccessToken();
        int status = mockMvc.perform(post("/admin/test-token")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":1}"))
                .andReturn().getResponse().getStatus();
        assertThat(status).isNotEqualTo(200);
    }
}
