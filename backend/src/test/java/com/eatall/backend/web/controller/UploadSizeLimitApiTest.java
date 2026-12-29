package com.eatall.backend.web.controller;

import com.eatall.backend.config.UploadLimitSettings;
import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.FileService;
import com.eatall.backend.service.MapService;
import com.eatall.backend.service.ReviewService;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #186 리뷰 작성·수정, 프로필 사진 업로드가 운영 multipart 한도에서
 * (1) 사진 합계 약 3MB(5장)는 거절되지 않고 (2) 한도를 넘으면 ApiResponse JSON(FILE400-9, HTTP 413)으로 오는지 본다.
 * MockMvc는 multipart 크기 한도를 거치지 않으므로 실제 Tomcat(RANDOM_PORT)에 HTTP로 보낸다.
 * 한도 값은 운영 설정(application.yaml)에서 그대로 가져온다. 서비스는 목으로 바꿔 파일을 쓰지 않는다.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@DisplayName("업로드 크기 한도 API (#186)")
class UploadSizeLimitApiTest {

    private static final int KB = 1024;
    private static final int MB = 1024 * KB;

    @DynamicPropertySource
    static void 운영_업로드_한도(DynamicPropertyRegistry registry) {
        for (String key : List.of(UploadLimitSettings.MAX_FILE_SIZE, UploadLimitSettings.MAX_REQUEST_SIZE,
                UploadLimitSettings.MAX_SWALLOW_SIZE)) {
            String value = UploadLimitSettings.raw(key);
            if (value != null) {
                registry.add(key, () -> value);
            }
        }
    }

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
    @MockitoBean
    private UserService userService;
    @MockitoBean
    private MapService mapService;

    private RestClient client() {
        return RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .requestFactory(new JdkClientHttpRequestFactory())
                .build();
    }

    private String userToken() {
        return jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken();
    }

    private static HttpEntity<ByteArrayResource> image(String filename, int size) {
        byte[] bytes = new byte[size];
        ByteArrayResource resource = new ByteArrayResource(bytes) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.IMAGE_JPEG);
        return new HttpEntity<>(resource, headers);
    }

    private static HttpEntity<String> jsonPart(String json) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        return new HttpEntity<>(json, headers);
    }

    private static MultiValueMap<String, Object> reviewBody(String reviewJson, int count, int eachSize) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("review", jsonPart(reviewJson));
        for (int i = 0; i < count; i++) {
            body.add("images", image("photo" + i + ".jpg", eachSize));
        }
        return body;
    }

    private ResponseEntity<String> send(HttpMethod method, String uri, MultiValueMap<String, Object> body) {
        return client().method(method)
                .uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userToken())
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(body)
                .retrieve()
                .onStatus(status -> true, (request, response) -> { })
                .toEntity(String.class);
    }

    private JsonNode json(ResponseEntity<String> response) throws Exception {
        assertThat(response.getHeaders().getContentType()).isNotNull();
        assertThat(response.getHeaders().getContentType().isCompatibleWith(MediaType.APPLICATION_JSON)).isTrue();
        return objectMapper.readTree(response.getBody());
    }

    private void 한도_초과_JSON_응답(ResponseEntity<String> response) throws Exception {
        assertThat(response.getStatusCode().value()).isEqualTo(413);
        JsonNode body = json(response);
        assertThat(body.get("isSuccess").asBoolean()).isFalse();
        assertThat(body.get("code").asText()).isEqualTo("FILE400-9");
        assertThat(body.get("message").asText()).isNotBlank();
        assertThat(body.has("result")).isFalse();
    }

    private static final String CREATE_JSON =
            "{\"markerId\":10,\"content\":\"맛있어요\",\"liked\":true,\"disliked\":false,\"tags\":[\"9\"]}";
    private static final String UPDATE_JSON =
            "{\"content\":\"수정\",\"liked\":true,\"disliked\":false,\"tags\":[],\"imageUrls\":[]}";

    @Test
    @DisplayName("리뷰 작성: 사진 5장 합계 약 3MB는 거절되지 않고 5장이 모두 전달된다")
    void 리뷰_작성_3MB_5장_성공() throws Exception {
        // 요청이 끝나면 임시 파일이 지워져 크기를 읽을 수 없으므로, 서비스가 불린 순간의 크기를 적어 둔다
        List<Long> receivedSizes = new java.util.ArrayList<>();
        given(fileService.saveImages(anyList())).willAnswer(invocation -> {
            List<MultipartFile> files = invocation.getArgument(0);
            files.forEach(file -> receivedSizes.add(file.getSize()));
            return List.of("a", "b", "c", "d", "e");
        });
        given(reviewService.createReview(any(ReviewRequestDTO.Create.class)))
                .willReturn(ReviewResponseDTO.Create.builder().reviewId(1L).markerId(10L).build());

        ResponseEntity<String> response = send(HttpMethod.POST, "/api/reviews",
                reviewBody(CREATE_JSON, 5, 600 * KB));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(json(response).get("isSuccess").asBoolean()).isTrue();
        assertThat(receivedSizes).hasSize(5).containsOnly(600L * KB);
    }

    @Test
    @DisplayName("리뷰 수정(multipart): 새 사진 5장 합계 약 3MB는 거절되지 않고 5장이 모두 전달된다")
    void 리뷰_수정_3MB_5장_성공() throws Exception {
        given(reviewService.updateReview(eq(99L), any(ReviewRequestDTO.Update.class), anyList()))
                .willReturn(ReviewResponseDTO.Info.builder().reviewId(99L).imageUrls(List.of()).tags(List.of()).build());

        ResponseEntity<String> response = send(HttpMethod.PUT, "/api/reviews/99",
                reviewBody(UPDATE_JSON, 5, 600 * KB));

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(json(response).get("isSuccess").asBoolean()).isTrue();
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<List<MultipartFile>> captor = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(reviewService).updateReview(eq(99L), any(ReviewRequestDTO.Update.class), captor.capture());
        assertThat(captor.getValue()).hasSize(5);
    }

    @Test
    @DisplayName("리뷰 작성: 한 장이 파일당 한도(10MB)를 넘으면 HTTP 413 + ApiResponse JSON FILE400-9, 서비스는 불리지 않는다")
    void 리뷰_작성_파일당_한도_초과는_JSON() throws Exception {
        ResponseEntity<String> response = send(HttpMethod.POST, "/api/reviews",
                reviewBody(CREATE_JSON, 1, 10 * MB + 1));

        한도_초과_JSON_응답(response);
        verifyNoInteractions(reviewService, fileService);
    }

    @Test
    @DisplayName("리뷰 수정(multipart): 한 장이 파일당 한도(10MB)를 넘으면 HTTP 413 + ApiResponse JSON FILE400-9")
    void 리뷰_수정_파일당_한도_초과는_JSON() throws Exception {
        ResponseEntity<String> response = send(HttpMethod.PUT, "/api/reviews/99",
                reviewBody(UPDATE_JSON, 1, 10 * MB + 1));

        한도_초과_JSON_응답(response);
        verifyNoInteractions(reviewService);
    }

    @Test
    @DisplayName("프로필 사진: 약 3MB 한 장은 거절되지 않는다 (리뷰와 같은 multipart 한도)")
    void 프로필_사진_3MB_성공() throws Exception {
        given(userService.updateProfileImage(anyLong(), any(UserRequestDTO.UpdateProfileImage.class), any(MultipartFile.class)))
                .willReturn(UserResponseDTO.ProfileImage.builder().build());
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("imageSource", "UPLOADED");
        body.add("image", image("me.jpg", 3 * MB));

        ResponseEntity<String> response = send(HttpMethod.PATCH, "/api/user/profile-image", body);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(json(response).get("isSuccess").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("프로필 사진: 파일당 한도(10MB)를 넘으면 리뷰와 같은 HTTP 413 + FILE400-9")
    void 프로필_사진_한도_초과는_JSON() throws Exception {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("imageSource", "UPLOADED");
        body.add("image", image("me.jpg", 10 * MB + 1));

        ResponseEntity<String> response = send(HttpMethod.PATCH, "/api/user/profile-image", body);

        한도_초과_JSON_응답(response);
        verifyNoInteractions(userService);
    }

    @Test
    @DisplayName("지도 대표 사진(#197): 약 3MB 한 장은 거절되지 않고 서비스에 그대로 전달된다")
    void 지도_썸네일_3MB_성공() throws Exception {
        List<Long> receivedSizes = new java.util.ArrayList<>();
        given(mapService.updateThumbnail(eq(7L), any(MultipartFile.class))).willAnswer(invocation -> {
            MultipartFile file = invocation.getArgument(1);
            receivedSizes.add(file.getSize());
            return MapResponseDTO.Thumbnail.builder().mapId(7L).thumbnailUrl("/api/reviews/images/map_x.jpg").build();
        });
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", image("map.jpg", 3 * MB));

        ResponseEntity<String> response = send(HttpMethod.PUT, "/api/map/7/thumbnail", body);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(json(response).get("isSuccess").asBoolean()).isTrue();
        assertThat(receivedSizes).containsExactly(3L * MB);
    }

    @Test
    @DisplayName("지도 대표 사진(#197): 파일당 한도(10MB)를 넘으면 리뷰와 같은 HTTP 413 + FILE400-9, 서비스는 불리지 않는다")
    void 지도_썸네일_10MB_초과는_413_FILE400_9() throws Exception {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("image", image("map.jpg", 10 * MB + 1));

        ResponseEntity<String> response = send(HttpMethod.PUT, "/api/map/7/thumbnail", body);

        한도_초과_JSON_응답(response);
        verifyNoInteractions(mapService);
    }

    @Test
    @DisplayName("실패 응답 본문은 기존 규칙대로 isSuccess·code·message만 있다")
    void 실패_응답_형식() throws Exception {
        ResponseEntity<String> response = send(HttpMethod.POST, "/api/reviews",
                reviewBody(CREATE_JSON, 1, 10 * MB + 1));

        JsonNode body = json(response);
        assertThat(body.fieldNames()).toIterable().containsExactlyInAnyOrder("isSuccess", "code", "message");
        assertThat(new String(response.getBody().getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8))
                .doesNotContain("<html");
    }
}
