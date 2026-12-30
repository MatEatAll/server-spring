package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #212-1 탈퇴 때 업로드한 프로필 사진 파일 삭제 조건.
 * 프로필 사진 주소의 앞부분(file.profile-upload.base-url)이 http로 시작하는 절대 주소여도
 * 우리 서버가 저장한 파일이면 커밋 뒤 지워지고, 카카오 등 외부 주소면 아무 파일도 지우지 않는다.
 * 파일 삭제는 커밋 뒤에 돌므로 클래스에 @Transactional을 두지 않는다.
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.base-url=http://localhost:8080/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("탈퇴 때 프로필 사진 파일 삭제 (#212)")
class WithdrawProfileImageApiTest {

    private static final Path PROFILE_DIR = createTempDir();
    private static final String BASE_URL = "http://localhost:8080/api/users/profile-images";

    @DynamicPropertySource
    static void 프로필_폴더(DynamicPropertyRegistry registry) {
        registry.add("file.profile-upload.path", PROFILE_DIR::toString);
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("withdraw-profile-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final List<Long> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        userIds.forEach(id -> userRepository.findById(id).ifPresent(userRepository::delete));
    }

    @Test
    @DisplayName("주소 앞부분이 http로 시작해도 우리 서버에 올린 프로필 사진 파일은 탈퇴 뒤 지워진다")
    void 절대_주소로_저장된_업로드_사진도_탈퇴_뒤_지워진다() throws Exception {
        String fileName = UUID.randomUUID() + ".jpg";
        Path file = Files.write(PROFILE_DIR.resolve(fileName), new byte[]{1, 2, 3});
        User user = saveUser("uploaded", BASE_URL + "/" + fileName);

        withdraw(user);

        assertThat(userRepository.findById(user.getId())).isEmpty();
        assertThat(Files.exists(file)).isFalse();
    }

    @Test
    @DisplayName("카카오 사진 주소면 같은 이름의 파일이 있어도 지우지 않는다")
    void 외부_사진_주소면_파일을_지우지_않는다() throws Exception {
        String fileName = UUID.randomUUID() + ".jpg";
        Path file = Files.write(PROFILE_DIR.resolve(fileName), new byte[]{1, 2, 3});
        User user = saveUser("kakao", "https://k.kakaocdn.net/dn/abc/" + fileName);

        withdraw(user);

        assertThat(userRepository.findById(user.getId())).isEmpty();
        assertThat(Files.exists(file)).isTrue();
    }

    private void withdraw(User user) throws Exception {
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
        mockMvc.perform(delete("/api/user/withdraw").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private User saveUser(String name, String profileImage) {
        User user = userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .profileImage(profileImage)
                .build());
        userIds.add(user.getId());
        return user;
    }
}
