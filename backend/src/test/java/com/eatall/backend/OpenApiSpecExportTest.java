package com.eatall.backend;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

/**
 * springdoc이 만든 OpenAPI 스펙(/v3/api-docs)을 파일로 저장합니다.
 * GitHub Actions의 API 변경 알림(.github/workflows/api-change-notifier.yml)이
 * 변경 전/후 커밋에서 이 테스트를 각각 실행해 스펙을 비교합니다.
 *
 * 포트를 열지 않고(MockMvc) 테스트 프로필(H2, 내장 Redis)로 컨텍스트만 띄웁니다.
 * 출력 경로: 환경변수 OPENAPI_OUTPUT (기본값 build/openapi.json)
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
class OpenApiSpecExportTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    @DisplayName("OpenAPI 스펙을 파일로 내보낸다")
    void exportOpenApiSpec() throws Exception {
        String spec = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        String output = System.getenv().getOrDefault("OPENAPI_OUTPUT", "build/openapi.json");
        Path path = Path.of(output).toAbsolutePath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, spec, StandardCharsets.UTF_8);
    }
}
