package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.FileService;
import com.eatall.backend.service.ReviewService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #186 요청 전체 한도(max-request-size)를 넘는 경우도 파일당 한도와 같은 JSON 오류로 오는지 본다.
 * 운영 요청 한도(100MB 이상)를 테스트에서 실제로 넘기면 무거우므로 한도만 작게 바꿔 같은 처리 경로를 확인한다.
 * 각 파일은 파일당 한도 안이고 합계만 요청 한도를 넘는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760",
        "spring.servlet.multipart.max-file-size=1MB",
        "spring.servlet.multipart.max-request-size=2MB"
})
@DisplayName("업로드 요청 전체 한도 초과 (#186)")
class UploadRequestSizeLimitApiTest {

    @LocalServerPort
    private int port;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private ReviewService reviewService;
    @MockitoBean
    private FileService fileService;

    private static HttpEntity<ByteArrayResource> image(String filename, int size) {
        ByteArrayResource resource = new ByteArrayResource(new byte[size]) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_JPEG);
        return new HttpEntity<>(resource, headers);
    }

    @Test
    @DisplayName("리뷰 작성: 파일마다 한도 안이어도 합계가 요청 한도를 넘으면 HTTP 413 + ApiResponse JSON FILE400-9")
    void 요청_전체_한도_초과는_JSON() throws Exception {
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("review", new HttpEntity<>("{\"markerId\":10,\"content\":\"맛있어요\"}", jsonHeaders));
        for (int i = 0; i < 3; i++) {
            body.add("images", image("photo" + i + ".jpg", 900 * 1024));
        }

        ResponseEntity<String> response = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestFactory(new JdkClientHttpRequestFactory())
                .build()
                .post()
                .uri("/api/reviews")
                .header(HttpHeaders.AUTHORIZATION,
                        "Bearer " + jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .onStatus(status -> true, (request, res) -> { })
                .toEntity(String.class);

        assertThat(response.getStatusCode().value()).isEqualTo(413);
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        JsonNode json = objectMapper.readTree(response.getBody());
        assertThat(json.get("isSuccess").asBoolean()).isFalse();
        assertThat(json.get("code").asText()).isEqualTo("FILE400-9");
        verifyNoInteractions(reviewService, fileService);
    }
}
