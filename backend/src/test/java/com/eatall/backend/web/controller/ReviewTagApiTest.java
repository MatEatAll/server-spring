package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.enums.ReviewTag;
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

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #133 추천 태그(8~14)가 리뷰 등록(multipart, 번호)·수정(JSON, 이름)에서 읽히고,
 * 조회 응답 tags에 이름으로 나가는지 API 경계에서 확인한다.
 * 서비스는 목으로 바꿔 요청 파싱·응답 직렬화만 본다. 설정은 ReviewUpdateApiTest와 같다.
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
@DisplayName("리뷰 추천 태그 API (#133)")
class ReviewTagApiTest {

    private static final List<ReviewTag> RECOMMEND_TAGS = List.of(
            ReviewTag.GOOD_ATMOSPHERE, ReviewTag.GOOD_TASTE, ReviewTag.LARGE_FOOD_QUANTITY,
            ReviewTag.FRIENDLY, ReviewTag.REASONABLE_PRICE, ReviewTag.QUICK_SERVING, ReviewTag.GOOD_HYGIENE);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;

    @MockitoBean
    private ReviewService reviewService;

    private String userToken() {
        return jwtTokenProvider.generateToken(1L, List.of("ROLE_USER")).getAccessToken();
    }

    private MockMultipartFile reviewPart(String json) {
        return new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
                json.getBytes(StandardCharsets.UTF_8));
    }

    private ReviewResponseDTO.Create created(List<ReviewTag> tags) {
        return ReviewResponseDTO.Create.builder()
                .reviewId(1L).markerId(10L).content("좋아요")
                .liked(true).disliked(false).tags(tags).imageUrls(List.of())
                .build();
    }

    private ReviewResponseDTO.Info info(boolean liked, List<ReviewTag> tags) {
        return ReviewResponseDTO.Info.builder()
                .reviewId(1L).markerId(10L).markerName("테스트 식당")
                .userId(1L).userNickname("testUser").content("내용")
                .liked(liked).disliked(!liked).tags(tags).imageUrls(List.of())
                .build();
    }

    @Test
    @DisplayName("등록: 추천 태그 번호 8~14(정수·문자열)를 보내면 7개 모두 서비스로 전달되고 응답 tags는 이름")
    void 등록_추천_태그_번호() throws Exception {
        given(reviewService.createReview(any(ReviewRequestDTO.Create.class))).willReturn(created(RECOMMEND_TAGS));

        mockMvc.perform(multipart("/api/reviews")
                        .file(reviewPart("{\"markerId\":10,\"content\":\"좋아요\",\"liked\":true,\"disliked\":false,"
                                + "\"tags\":[8,\"9\",10,\"11\",12,13,\"14\"]}"))
                        .header("Authorization", "Bearer " + userToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.tags[0]").value("GOOD_ATMOSPHERE"))
                .andExpect(jsonPath("$.result.tags[6]").value("GOOD_HYGIENE"));

        ArgumentCaptor<ReviewRequestDTO.Create> captor = ArgumentCaptor.forClass(ReviewRequestDTO.Create.class);
        verify(reviewService).createReview(captor.capture());
        assertThat(captor.getValue().getTags()).containsExactlyElementsOf(RECOMMEND_TAGS);
    }

    @Test
    @DisplayName("등록: 추천 리뷰에 비추천 태그가 섞여 와도 거절·누락 없이 그대로 전달한다 (PL 결정)")
    void 등록_섞인_태그는_그대로() throws Exception {
        given(reviewService.createReview(any(ReviewRequestDTO.Create.class)))
                .willReturn(created(List.of(ReviewTag.GOOD_TASTE, ReviewTag.TOO_EXPENSIVE)));

        mockMvc.perform(multipart("/api/reviews")
                        .file(reviewPart("{\"markerId\":10,\"content\":\"좋아요\",\"liked\":true,\"disliked\":false,"
                                + "\"tags\":[9,5]}"))
                        .header("Authorization", "Bearer " + userToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        ArgumentCaptor<ReviewRequestDTO.Create> captor = ArgumentCaptor.forClass(ReviewRequestDTO.Create.class);
        verify(reviewService).createReview(captor.capture());
        assertThat(captor.getValue().getLiked()).isTrue();
        assertThat(captor.getValue().getTags()).containsExactly(ReviewTag.GOOD_TASTE, ReviewTag.TOO_EXPENSIVE);
    }

    @Test
    @DisplayName("수정: 추천 태그 이름을 보내면 서비스로 전달되고 응답 tags는 이름")
    void 수정_추천_태그_이름() throws Exception {
        given(reviewService.updateReview(eq(1L), any(ReviewRequestDTO.Update.class)))
                .willReturn(info(true, List.of(ReviewTag.FRIENDLY, ReviewTag.QUICK_SERVING)));

        mockMvc.perform(put("/api/reviews/1")
                        .header("Authorization", "Bearer " + userToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"내용\",\"liked\":true,\"disliked\":false,"
                                + "\"tags\":[\"FRIENDLY\",\"QUICK_SERVING\"],\"imageUrls\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.tags[0]").value("FRIENDLY"))
                .andExpect(jsonPath("$.result.tags[1]").value("QUICK_SERVING"));

        ArgumentCaptor<ReviewRequestDTO.Update> captor = ArgumentCaptor.forClass(ReviewRequestDTO.Update.class);
        verify(reviewService).updateReview(eq(1L), captor.capture());
        assertThat(captor.getValue().getTags()).containsExactly(ReviewTag.FRIENDLY, ReviewTag.QUICK_SERVING);
    }

    @Test
    @DisplayName("수정: 비추천 리뷰에 추천 태그가 섞여 와도 400 없이 그대로 전달한다 (PL 결정)")
    void 수정_섞인_태그는_그대로() throws Exception {
        given(reviewService.updateReview(eq(1L), any(ReviewRequestDTO.Update.class)))
                .willReturn(info(false, List.of(ReviewTag.UNFRIENDLY, ReviewTag.GOOD_HYGIENE)));

        mockMvc.perform(put("/api/reviews/1")
                        .header("Authorization", "Bearer " + userToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"내용\",\"liked\":false,\"disliked\":true,"
                                + "\"tags\":[\"UNFRIENDLY\",\"GOOD_HYGIENE\"],\"imageUrls\":[]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        ArgumentCaptor<ReviewRequestDTO.Update> captor = ArgumentCaptor.forClass(ReviewRequestDTO.Update.class);
        verify(reviewService).updateReview(eq(1L), captor.capture());
        assertThat(captor.getValue().getDisliked()).isTrue();
        assertThat(captor.getValue().getTags()).containsExactly(ReviewTag.UNFRIENDLY, ReviewTag.GOOD_HYGIENE);
    }

    @Test
    @DisplayName("조회: 상세 응답 tags에 추천 태그가 이름으로 나온다")
    void 조회_추천_태그_이름() throws Exception {
        given(reviewService.getReview(1L)).willReturn(info(true, List.of(ReviewTag.GOOD_TASTE, ReviewTag.REASONABLE_PRICE)));

        mockMvc.perform(get("/api/reviews/1")
                        .header("Authorization", "Bearer " + userToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.tags[0]").value("GOOD_TASTE"))
                .andExpect(jsonPath("$.result.tags[1]").value("REASONABLE_PRICE"));
    }
}
