package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.service.ReviewService;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #135 같은 주소 PUT /api/reviews/{reviewId}가 요청 형식(Content-Type)에 따라
 * 기존 JSON 처리 메서드와 새 multipart 처리 메서드로 나뉘는지 확인한다.
 * 서비스는 목으로 바꿔 라우팅·요청 파싱·검증·인증만 본다. 설정은 InvalidTokenApiTest와 같다.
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
@DisplayName("리뷰 수정 API - JSON·multipart 라우팅 (#135)")
class ReviewUpdateApiTest {

    private static final String URL = "/api/reviews/1";
    private static final String REVIEW_JSON =
            "{\"content\":\"수정된 내용\",\"liked\":true,\"disliked\":false,"
                    + "\"tags\":[\"1\"],\"imageUrls\":[\"/api/reviews/images/aaa.jpg\"]}";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private ReviewService reviewService;

    private String userToken() {
        return jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken();
    }

    private ReviewResponseDTO.Info info(List<String> imageUrls) {
        return ReviewResponseDTO.Info.builder()
                .reviewId(1L)
                .markerId(10L)
                .markerName("테스트 식당")
                .userId(1L)
                .userNickname("testUser")
                .content("수정된 내용")
                .liked(true)
                .disliked(false)
                .tags(List.of())
                .imageUrls(imageUrls)
                .build();
    }

    private MockMultipartHttpServletRequestBuilder multipartPut(String reviewJson, MockMultipartFile... images) {
        MockMultipartHttpServletRequestBuilder builder = multipart(URL);
        builder.file(new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
                reviewJson.getBytes(StandardCharsets.UTF_8)));
        for (MockMultipartFile image : images) {
            builder.file(image);
        }
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });
        return builder;
    }

    @Test
    @DisplayName("JSON 수정 요청은 기존 메서드(새 사진 없음)로 처리된다")
    void JSON_요청은_기존_메서드로_간다() throws Exception {
        given(reviewService.updateReview(eq(1L), any(ReviewRequestDTO.Update.class)))
                .willReturn(info(List.of("/api/reviews/images/aaa.jpg")));

        mockMvc.perform(put(URL)
                        .header("Authorization", "Bearer " + userToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(REVIEW_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.imageUrls[0]").value("/api/reviews/images/aaa.jpg"));

        ArgumentCaptor<ReviewRequestDTO.Update> captor = ArgumentCaptor.forClass(ReviewRequestDTO.Update.class);
        verify(reviewService, times(1)).updateReview(eq(1L), captor.capture());
        verify(reviewService, never()).updateReview(anyLong(), any(ReviewRequestDTO.Update.class), anyList());
        assertThat(captor.getValue().getContent()).isEqualTo("수정된 내용");
        assertThat(captor.getValue().getImageUrls()).containsExactly("/api/reviews/images/aaa.jpg");
    }

    @Test
    @DisplayName("multipart 수정 요청은 새 메서드로 가서 review 파트와 새 사진 파일들이 서비스에 전달된다")
    @SuppressWarnings("unchecked")
    void multipart_요청은_새_메서드로_간다() throws Exception {
        given(reviewService.updateReview(eq(1L), any(ReviewRequestDTO.Update.class), anyList()))
                .willReturn(info(List.of("/api/reviews/images/aaa.jpg",
                        "/api/reviews/images/uuid-1.jpg", "/api/reviews/images/uuid-2.png")));

        MockMultipartFile img1 = new MockMultipartFile("images", "new1.jpg", "image/jpeg", new byte[]{1, 2});
        MockMultipartFile img2 = new MockMultipartFile("images", "new2.png", "image/png", new byte[]{3, 4});

        mockMvc.perform(multipartPut(REVIEW_JSON, img1, img2)
                        .header("Authorization", "Bearer " + userToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.imageUrls.length()").value(3));

        ArgumentCaptor<ReviewRequestDTO.Update> requestCaptor = ArgumentCaptor.forClass(ReviewRequestDTO.Update.class);
        ArgumentCaptor<List<MultipartFile>> filesCaptor = ArgumentCaptor.forClass(List.class);
        verify(reviewService, times(1)).updateReview(eq(1L), requestCaptor.capture(), filesCaptor.capture());
        verify(reviewService, never()).updateReview(anyLong(), any(ReviewRequestDTO.Update.class));

        assertThat(requestCaptor.getValue().getContent()).isEqualTo("수정된 내용");
        assertThat(requestCaptor.getValue().getImageUrls()).containsExactly("/api/reviews/images/aaa.jpg");
        assertThat(requestCaptor.getValue().getTags()).hasSize(1);
        assertThat(filesCaptor.getValue()).extracting(MultipartFile::getOriginalFilename)
                .containsExactly("new1.jpg", "new2.png");
    }

    // #229 전에는 컨트롤러 검증(@NotBlank)이 빈 content를 VALIDATION400-2로 막았다.
    // #229부터 답·사진이 있으면 글 없이 저장하므로 판정은 수정 뒤 상태를 아는 서비스가 한다(실제 거절·통과는 ReviewAnswersApiTest).
    @Test
    @DisplayName("multipart 요청의 review.content가 비어 있어도 컨트롤러에서 막지 않고 새 사진과 함께 서비스로 넘긴다 (#229)")
    @SuppressWarnings("unchecked")
    void multipart_내용이_비어도_서비스로_넘긴다() throws Exception {
        given(reviewService.updateReview(eq(1L), any(ReviewRequestDTO.Update.class), anyList()))
                .willReturn(info(List.of("/api/reviews/images/uuid-1.jpg")));

        mockMvc.perform(multipartPut("{\"content\":\"\",\"imageUrls\":[]}",
                                new MockMultipartFile("images", "new1.jpg", "image/jpeg", new byte[]{1}))
                        .header("Authorization", "Bearer " + userToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        ArgumentCaptor<ReviewRequestDTO.Update> requestCaptor = ArgumentCaptor.forClass(ReviewRequestDTO.Update.class);
        ArgumentCaptor<List<MultipartFile>> filesCaptor = ArgumentCaptor.forClass(List.class);
        verify(reviewService, times(1)).updateReview(eq(1L), requestCaptor.capture(), filesCaptor.capture());
        assertThat(requestCaptor.getValue().getContent()).isEmpty();
        assertThat(requestCaptor.getValue().getAnswers()).isNull();
        assertThat(filesCaptor.getValue()).hasSize(1);
    }

    @Test
    @DisplayName("토큰 없이 multipart 수정 요청을 보내면 401 COMMON401")
    void 토큰_없는_multipart_요청은_401() throws Exception {
        mockMvc.perform(multipartPut(REVIEW_JSON,
                        new MockMultipartFile("images", "new1.jpg", "image/jpeg", new byte[]{1})))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));

        verifyNoInteractions(reviewService);
    }
}
