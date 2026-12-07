package com.eatall.backend.service;

import com.eatall.backend.apiPayload.exception.handler.FileExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.*;
import com.eatall.backend.service.validator.MapValidator;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

/**
 * #135 리뷰 수정 시 새 사진 추가 + 기존 결함(남긴 사진 파일 삭제, 남의 사진 주소 저장) 재현 테스트.
 * 리뷰_테스트.java와 같은 구성(Mockito + MockedStatic AuthenticationUtil)이지만 PR #169와의 충돌을 피하려고 새 파일에 둔다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("리뷰 수정 - 사진 유지·추가·삭제 규칙 (#135)")
class 리뷰_수정_사진_테스트 {

    private static final String BASE = "/api/reviews/images/";

    @InjectMocks
    private ReviewService reviewService;

    @Mock
    private MarkerRepository markerRepository;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private ReviewCategoryRepository reviewCategoryRepository;
    @Mock
    private ReviewPictureRepository reviewPictureRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private FileService fileService;
    @Mock
    private FcmService fcmService;
    @Mock
    private MapValidator mapValidator;

    private MockedStatic<AuthenticationUtil> authenticationUtilMock;

    private User testUser;
    private Marker testMarker;

    @BeforeEach
    void setUp() {
        authenticationUtilMock = mockStatic(AuthenticationUtil.class);
        authenticationUtilMock.when(AuthenticationUtil::getAuthenticatedUserId).thenReturn(1L);

        testUser = User.builder().id(1L).nickname("testUser").roleName(RoleType.ROLE_USER).build();
        Map testMap = Map.builder().id(1L).build();
        testMarker = Marker.builder().id(10L).name("테스트 식당").map(testMap).build();
    }

    @AfterEach
    void tearDown() {
        authenticationUtilMock.close();
    }

    // ---------- 헬퍼 ----------

    private Review givenReview(User author, String... filenames) {
        Review review = Review.builder()
                .id(100L)
                .user(author)
                .marker(testMarker)
                .content("원래 내용")
                .liked(false)
                .disliked(false)
                .pictures(new ArrayList<>())
                .categories(new ArrayList<>())
                .build();
        for (String filename : filenames) {
            review.addPicture(ReviewPicture.builder().picture(BASE + filename).build());
        }
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        given(reviewRepository.findByIdWithUserParticipation(100L, 1L))
                .willReturn(Optional.of(new ReviewWithParticipationDto(review, MapParticipation.builder().build())));
        return review;
    }

    private ReviewRequestDTO.Update request(String... keepFilenames) {
        ReviewRequestDTO.Update request = new ReviewRequestDTO.Update();
        request.setContent("수정된 내용");
        request.setLiked(true);
        request.setDisliked(false);
        List<String> urls = new ArrayList<>();
        for (String filename : keepFilenames) {
            urls.add(BASE + filename);
        }
        request.setImageUrls(urls);
        return request;
    }

    private MockMultipartFile image(String name) {
        return new MockMultipartFile("images", name, "image/jpeg", new byte[]{1, 2, 3});
    }

    private String[] names(String prefix, int count) {
        String[] result = new String[count];
        for (int i = 0; i < count; i++) {
            result[i] = prefix + i + ".jpg";
        }
        return result;
    }

    // ---------- 결함 1: 남긴 사진의 파일이 지워지던 문제 ----------

    @Test
    @DisplayName("남긴 기존 사진의 파일은 지우지 않고 빠진 사진의 파일만 지운다")
    void 남긴_기존_사진의_파일은_지우지_않는다() {
        givenReview(testUser, "a.jpg", "b.jpg");

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request("a.jpg"));

        assertEquals(List.of(BASE + "a.jpg"), result.getImageUrls());
        verify(fileService, times(1)).deleteFile("b.jpg");
        verify(fileService, never()).deleteFile("a.jpg");
    }

    @Test
    @DisplayName("JSON 수정에서 기존 사진을 모두 남기면 파일을 하나도 지우지 않는다")
    void JSON_수정에서_기존_사진을_모두_남기면_파일을_하나도_지우지_않는다() {
        Review review = givenReview(testUser, "a.jpg", "b.jpg");
        ReviewPicture picA = review.getPictures().get(0);
        ReviewPicture picB = review.getPictures().get(1);

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request("a.jpg", "b.jpg"));

        assertEquals(List.of(BASE + "a.jpg", BASE + "b.jpg"), result.getImageUrls());
        verify(fileService, never()).deleteFile(anyString());
        // 남긴 사진은 같은 엔티티 인스턴스가 그대로 붙어 있다 (행을 지우고 다시 만들지 않음)
        assertSame(picA, review.getPictures().get(0));
        assertSame(picB, review.getPictures().get(1));
        assertSame(review, picA.getReview());
    }

    // ---------- 결함 2: 남의 사진 주소를 자기 리뷰에 붙일 수 있던 문제 ----------

    @Test
    @DisplayName("이 리뷰의 사진이 아닌 주소는 무시한다")
    void 다른_리뷰의_사진_주소는_무시한다() {
        givenReview(testUser, "a.jpg");

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request("a.jpg", "x.jpg"));

        assertEquals(List.of(BASE + "a.jpg"), result.getImageUrls());
        verify(fileService, never()).deleteFile(anyString());
    }

    // ---------- 새 사진 추가 ----------

    @Test
    @DisplayName("새 사진을 추가하면 남긴 기존 사진 뒤에 보낸 순서대로 붙는다")
    void 새_사진을_추가하면_기존_사진_뒤에_붙는다() {
        givenReview(testUser, "a.jpg", "b.jpg");
        MockMultipartFile new1 = image("new1.jpg");
        MockMultipartFile new2 = image("new2.png");
        given(fileService.saveImage(new1)).willReturn(BASE + "uuid-1.jpg");
        given(fileService.saveImage(new2)).willReturn(BASE + "uuid-2.png");

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request("a.jpg"), List.of(new1, new2));

        assertEquals(List.of(BASE + "a.jpg", BASE + "uuid-1.jpg", BASE + "uuid-2.png"), result.getImageUrls());
        verify(fileService, times(1)).deleteFile("b.jpg");
        verify(fileService, never()).deleteFile("a.jpg");
        verify(fileService, never()).deleteFile("uuid-1.jpg");
        verify(fileService, never()).deleteFile("uuid-2.png");
    }

    @Test
    @DisplayName("남길 사진 + 새 사진이 10장을 넘으면 파일을 저장하지 않고 REVIEW400-2")
    void 사진_합계가_10장을_넘으면_REVIEW400_2() {
        String[] existing = names("old", 8);
        givenReview(testUser, existing);

        ReviewExceptionHandler ex = assertThrows(ReviewExceptionHandler.class, () ->
                reviewService.updateReview(100L, request(existing),
                        List.of(image("n1.jpg"), image("n2.jpg"), image("n3.jpg"))));

        assertEquals("REVIEW400-2", ex.getErrorReason().getCode());
        assertEquals(ErrorStatus.REVIEW_IMAGE_LIMIT_EXCEEDED.getCode(), ex.getErrorReason().getCode());
        verify(fileService, never()).saveImage(any(MultipartFile.class));
        verify(fileService, never()).saveImages(anyList());
        verify(fileService, never()).deleteFile(anyString());
    }

    @Test
    @DisplayName("남길 사진 + 새 사진이 정확히 10장이면 성공")
    void 사진_합계가_정확히_10장이면_성공() {
        String[] existing = names("old", 8);
        givenReview(testUser, existing);
        MockMultipartFile n1 = image("n1.jpg");
        MockMultipartFile n2 = image("n2.jpg");
        given(fileService.saveImage(n1)).willReturn(BASE + "uuid-1.jpg");
        given(fileService.saveImage(n2)).willReturn(BASE + "uuid-2.jpg");

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request(existing), List.of(n1, n2));

        assertEquals(10, result.getImageUrls().size());
        verify(fileService, never()).deleteFile(anyString());
    }

    @Test
    @DisplayName("남의 리뷰면 파일을 저장하지 않고 REVIEW400-1")
    void 남의_리뷰면_파일을_저장하지_않고_REVIEW400_1() {
        User other = User.builder().id(2L).nickname("other").roleName(RoleType.ROLE_USER).build();
        givenReview(other, "a.jpg");

        ReviewExceptionHandler ex = assertThrows(ReviewExceptionHandler.class, () ->
                reviewService.updateReview(100L, request("a.jpg"), List.of(image("n1.jpg"))));

        assertEquals("REVIEW400-1", ex.getErrorReason().getCode());
        verify(fileService, never()).saveImage(any(MultipartFile.class));
        verify(fileService, never()).saveImages(anyList());
        verify(fileService, never()).deleteFile(anyString());
    }

    @Test
    @DisplayName("DB 처리 중 실패하면 새로 저장한 파일을 지우고, 빠진 사진 파일은 지우지 않는다")
    void DB_처리_중_실패하면_새로_저장한_파일을_지운다() {
        givenReview(testUser, "a.jpg", "b.jpg");
        MockMultipartFile n1 = image("n1.jpg");
        given(fileService.saveImage(n1)).willReturn(BASE + "uuid-1.jpg");
        given(reviewCategoryRepository.saveAll(anyList())).willThrow(new RuntimeException("DB 오류"));
        ReviewRequestDTO.Update request = request("a.jpg");
        request.setTags(List.of(ReviewTag.UNCOMFORTABLE_SPACE));

        assertThrows(RuntimeException.class, () ->
                reviewService.updateReview(100L, request, List.of(n1)));

        verify(fileService, times(1)).deleteFile("uuid-1.jpg");
        verify(fileService, never()).deleteFile("a.jpg");
        verify(fileService, never()).deleteFile("b.jpg");
    }

    @Test
    @DisplayName("새 파일 저장 중 하나가 실패하면 앞서 저장한 새 파일을 지운다")
    void 새_파일_저장_중_실패하면_앞서_저장한_파일을_지운다() {
        givenReview(testUser, "a.jpg");
        MockMultipartFile ok = image("ok.jpg");
        MockMultipartFile bad = new MockMultipartFile("images", "bad.exe", "application/octet-stream", new byte[]{1});
        given(fileService.saveImage(ok)).willReturn(BASE + "uuid-ok.jpg");
        given(fileService.saveImage(bad)).willThrow(new FileExceptionHandler(ErrorStatus.INVALID_FILE_EXTENSION));

        FileExceptionHandler ex = assertThrows(FileExceptionHandler.class, () ->
                reviewService.updateReview(100L, request("a.jpg"), List.of(ok, bad)));

        assertEquals("FILE400-5", ex.getErrorReason().getCode());
        verify(fileService, times(1)).deleteFile("uuid-ok.jpg");
        verify(fileService, never()).deleteFile("a.jpg");
    }

    @Test
    @DisplayName("새 사진 없이 JSON으로 고치면 10장을 넘는 옛 리뷰도 개수 검사를 하지 않는다")
    void 새_사진_없이_JSON으로_고치면_개수_검사를_하지_않는다() {
        String[] existing = names("old", 12);
        givenReview(testUser, existing);

        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request(existing));

        assertEquals(12, result.getImageUrls().size());
        verify(fileService, never()).deleteFile(anyString());
        verify(fileService, never()).saveImage(any(MultipartFile.class));
    }
}
