package com.eatall.backend.service;

import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageType;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.*;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("리뷰 서비스 테스트 - 핵심 로직 (Mock)")
class 리뷰_테스트 {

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
    private ReviewAnswerRepository reviewAnswerRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private FileService fileService;

    @Mock
    private FcmService fcmService;

    @Mock
    private com.eatall.backend.service.validator.MapValidator mapValidator;

    private MockedStatic<AuthenticationUtil> authenticationUtilMock;
    
    private User testUser;
    private Map testMap;
    private Marker testMarker;

    @BeforeEach
    void setUp() {
        authenticationUtilMock = mockStatic(AuthenticationUtil.class);
        authenticationUtilMock.when(AuthenticationUtil::getAuthenticatedUserId).thenReturn(1L);

        testUser = User.builder().id(1L).nickname("testUser").roleName(RoleType.ROLE_USER).build();
        Map testMap = Map.builder()
                .id(1L)
                .build();
        testMarker = Marker.builder().id(10L).name("테스트 식당").map(testMap).build();
    }

    @AfterEach
    void tearDown() {
        authenticationUtilMock.close();
    }

    @Test
    @DisplayName("리뷰 작성 성공")
    void createReview_Success() {
        // given
        ReviewRequestDTO.Create request = mock(ReviewRequestDTO.Create.class);
        given(request.getMarkerId()).willReturn(10L);
        given(request.getContent()).willReturn("맛있어요");
        given(request.getLiked()).willReturn(true);
        given(request.getDisliked()).willReturn(false);
        given(request.getImageUrls()).willReturn(List.of("http://test.com/img1.jpg"));

        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(markerRepository.findActiveByIdWithUserParticipation(10L, 1L)).willReturn(Optional.of(new MarkerWithParticipationDto(testMarker, participation)));
        
        Review review = spy(Review.builder().id(100L).marker(testMarker).user(testUser).pictures(new ArrayList<>()).categories(new ArrayList<>()).build());
        given(reviewRepository.save(any(Review.class))).willReturn(review);

        // when
        ReviewResponseDTO.Create result = reviewService.createReview(request);

        // then
        assertNotNull(result);
        verify(reviewRepository, times(1)).save(any(Review.class));
        // #177: 리뷰 알림 data에 mapId·markerId를 넘긴다
        verify(fcmService).sendToMapMembers(
                eq(com.eatall.backend.domain.enums.NotificationType.REVIEW_CREATED),
                eq(1L),
                eq(1L),
                eq("testUser"),
                eq("테스트 식당"),
                eq(100L),
                eq(java.util.Map.of("mapId", "1", "markerId", "10")));
    }

    @Test
    @DisplayName("리뷰 작성 실패 - 권한 없음")
    void createReview_Fail_NotUserRole() {
        // given
        User adminUser = User.builder().id(1L).roleName(RoleType.ROLE_ADMIN).build();
        given(userRepository.findById(1L)).willReturn(Optional.of(adminUser));
        
        ReviewRequestDTO.Create request = mock(ReviewRequestDTO.Create.class);

        // when & then
        assertThrows(ReviewExceptionHandler.class, () -> reviewService.createReview(request));
    }

    @Test
    @DisplayName("리뷰 수정 성공 - 이미지 교체 포함")
    void updateReview_Success() {
        // given
        ReviewRequestDTO.Update request = mock(ReviewRequestDTO.Update.class);
        given(request.getContent()).willReturn("수정된 내용");
        given(request.getImageUrls()).willReturn(List.of("http://test.com/new_img.jpg"));

        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        
        Review originalReview = spy(Review.builder()
                .id(100L)
                .user(testUser)
                .marker(testMarker)
                .content("원래 내용")
                .pictures(new ArrayList<>())
                .categories(new ArrayList<>())
                .build());
                
        ReviewPicture oldPic = ReviewPicture.builder().picture("http://old.com/old.jpg").build();
        originalReview.addPicture(oldPic);

        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(reviewRepository.findByIdWithUserParticipation(100L, 1L)).willReturn(Optional.of(new ReviewWithParticipationDto(originalReview, participation)));

        // when
        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request);

        // then
        assertNotNull(result);
        verify(fileService, times(1)).deleteFile("old.jpg");
        verify(originalReview, times(1)).update(any(), anyBoolean(), anyBoolean());
        verify(originalReview, times(1)).clearPictures();
    }

    @Test
    @DisplayName("리뷰 삭제 성공 - 연관 파일/엔티티 정리 확인")
    void deleteReview_Success() {
        // given
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        
        Review review = spy(Review.builder()
                .id(100L)
                .user(testUser)
                .marker(testMarker)
                .pictures(new ArrayList<>())
                .categories(new ArrayList<>())
                .build());
                
        ReviewPicture pic = ReviewPicture.builder().picture("http://test.com/test.jpg").build();
        review.addPicture(pic);

        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(reviewRepository.findByIdWithUserParticipation(100L, 1L)).willReturn(Optional.of(new ReviewWithParticipationDto(review, participation)));

        // when
        reviewService.deleteReview(100L);

        // then
        verify(fileService, times(1)).deleteFile("test.jpg");
        verify(review, times(1)).clearPictures();
        verify(review, times(1)).clearCategories();
        verify(reviewRepository, times(1)).delete(review);
    }

    @Test
    @DisplayName("마커별 리뷰 목록 - 각 리뷰에 작성자 프로필 사진(profileImage)이 포함된다 (#134)")
    void getReviewsByMarker_IncludesAuthorProfileImage() {
        // given
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(markerRepository.findActiveByIdWithUserParticipation(10L, 1L)).willReturn(Optional.of(new MarkerWithParticipationDto(testMarker, participation)));

        User customAuthor = User.builder().id(2L).nickname("사자회원").customImageType(ImageType.LION).roleName(RoleType.ROLE_USER).build();
        User uploadedAuthor = User.builder().id(3L).nickname("사진회원").profileImage("https://img.example.com/profile/3.jpg").roleName(RoleType.ROLE_USER).build();
        User noImageAuthor = User.builder().id(4L).nickname("기본회원").roleName(RoleType.ROLE_USER).build();

        Review customReview = Review.builder().id(201L).marker(testMarker).user(customAuthor).content("a").liked(true).disliked(false).build();
        Review uploadedReview = Review.builder().id(202L).marker(testMarker).user(uploadedAuthor).content("b").liked(true).disliked(false).build();
        Review noImageReview = Review.builder().id(203L).marker(testMarker).user(noImageAuthor).content("c").liked(false).disliked(true).build();
        Review withdrawnReview = Review.builder().id(204L).marker(testMarker).user(null).content("d").liked(false).disliked(false).build();

        given(reviewRepository.findByMarkerIdOrderByCreatedAtDesc(10L))
                .willReturn(List.of(customReview, uploadedReview, noImageReview, withdrawnReview));
        given(reviewRepository.countByMarkerId(10L)).willReturn(4L);

        // when
        ReviewResponseDTO.MarkerReviews result = reviewService.getReviewsByMarker(10L);

        // then
        List<ReviewResponseDTO.Info> reviews = result.getReviews();
        assertEquals(4, reviews.size());

        // 기본 동물 사진을 고른 작성자: CUSTOM + 동물 종류
        UserResponseDTO.ProfileImageInfo custom = reviews.get(0).getProfileImage();
        assertNotNull(custom);
        assertEquals(ProfileImageType.CUSTOM, custom.getImageSource());
        assertEquals(ImageType.LION, custom.getCustomImageType());
        assertNull(custom.getProfileImageUrl());

        // 사진을 올린 작성자: UPLOADED + URL
        UserResponseDTO.ProfileImageInfo uploaded = reviews.get(1).getProfileImage();
        assertNotNull(uploaded);
        assertEquals(ProfileImageType.UPLOADED, uploaded.getImageSource());
        assertEquals("https://img.example.com/profile/3.jpg", uploaded.getProfileImageUrl());
        assertNull(uploaded.getCustomImageType());

        // 사진 정보가 없는 작성자: 지도 멤버 응답과 같이 객체는 있고 값은 모두 null
        UserResponseDTO.ProfileImageInfo noImage = reviews.get(2).getProfileImage();
        assertNotNull(noImage);
        assertNull(noImage.getImageSource());
        assertNull(noImage.getProfileImageUrl());
        assertNull(noImage.getCustomImageType());

        // 탈퇴한 작성자: profileImage null, 기존 필드는 그대로
        assertNull(reviews.get(3).getProfileImage());
        assertNull(reviews.get(3).getUserId());
        assertEquals(com.eatall.backend.domain.constant.UserConstant.WITHDRAWN_USER_NICKNAME, reviews.get(3).getUserNickname());

        // 기존 필드 유지
        assertEquals(201L, reviews.get(0).getReviewId());
        assertEquals(2L, reviews.get(0).getUserId());
        assertEquals("사자회원", reviews.get(0).getUserNickname());
        assertEquals(10L, reviews.get(0).getMarkerId());
        assertEquals("테스트 식당", reviews.get(0).getMarkerName());
        assertEquals(4L, result.getTotalReviews());
    }

    @Test
    @DisplayName("내 리뷰 목록 - 각 리뷰에 내 프로필 사진(profileImage)이 포함된다 (#134)")
    void getMyReviews_IncludesAuthorProfileImage() {
        // given
        User me = User.builder().id(1L).nickname("testUser").customImageType(ImageType.DUCK).roleName(RoleType.ROLE_USER).build();
        given(userRepository.findById(1L)).willReturn(Optional.of(me));

        Review myReview = Review.builder().id(301L).marker(testMarker).user(me).content("내 리뷰").liked(true).disliked(false).build();
        given(reviewRepository.findByUserIdOrderByCreatedAtDesc(1L)).willReturn(List.of(myReview));

        // when
        List<ReviewResponseDTO.Info> result = reviewService.getMyReviews();

        // then
        assertEquals(1, result.size());
        UserResponseDTO.ProfileImageInfo profileImage = result.get(0).getProfileImage();
        assertNotNull(profileImage);
        assertEquals(ProfileImageType.CUSTOM, profileImage.getImageSource());
        assertEquals(ImageType.DUCK, profileImage.getCustomImageType());
        assertEquals("testUser", result.get(0).getUserNickname());
    }

    // ===== #133 추천 태그 / 섞인 태그는 그대로 저장 (PL 결정) =====

    @Test
    @DisplayName("리뷰 작성 - 추천 리뷰에 추천·비추천 태그가 섞여 와도 받은 그대로 모두 저장하고 응답한다 (#133)")
    @SuppressWarnings("unchecked")
    void createReview_LikedWithMixedTags_SavedAsIs() {
        // given
        List<ReviewTag> tags = List.of(ReviewTag.GOOD_TASTE, ReviewTag.BAD_TASTE, ReviewTag.GOOD_HYGIENE);
        ReviewRequestDTO.Create request = ReviewRequestDTO.Create.builder()
                .markerId(10L).content("맛있지만 비싸요").liked(true).disliked(false).tags(tags)
                .build();

        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(markerRepository.findActiveByIdWithUserParticipation(10L, 1L)).willReturn(Optional.of(new MarkerWithParticipationDto(testMarker, participation)));
        Review saved = Review.builder().id(100L).marker(testMarker).user(testUser).content("맛있지만 비싸요")
                .liked(true).disliked(false).pictures(new ArrayList<>()).categories(new ArrayList<>()).build();
        given(reviewRepository.save(any(Review.class))).willReturn(saved);
        given(reviewCategoryRepository.saveAll(any())).willAnswer(inv -> inv.getArgument(0));

        // when
        ReviewResponseDTO.Create result = reviewService.createReview(request);

        // then
        ArgumentCaptor<List<ReviewCategory>> captor = ArgumentCaptor.forClass(List.class);
        verify(reviewCategoryRepository).saveAll(captor.capture());
        assertEquals(tags, captor.getValue().stream().map(ReviewCategory::getTag).toList());
        assertEquals(tags, result.getTags());
        assertTrue(result.getLiked());
    }

    @Test
    @DisplayName("리뷰 수정 - 비추천 리뷰에 추천 태그가 섞여 와도 받은 그대로 모두 저장하고 응답한다 (#133)")
    @SuppressWarnings("unchecked")
    void updateReview_DislikedWithMixedTags_SavedAsIs() {
        // given
        List<ReviewTag> tags = List.of(ReviewTag.UNFRIENDLY, ReviewTag.FRIENDLY, ReviewTag.QUICK_SERVING);
        ReviewRequestDTO.Update request = new ReviewRequestDTO.Update();
        request.setContent("불친절했어요");
        request.setLiked(false);
        request.setDisliked(true);
        request.setTags(tags);
        request.setImageUrls(List.of());

        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        Review original = Review.builder().id(100L).user(testUser).marker(testMarker).content("원래 내용")
                .liked(true).disliked(false).pictures(new ArrayList<>()).categories(new ArrayList<>()).build();
        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(reviewRepository.findByIdWithUserParticipation(100L, 1L)).willReturn(Optional.of(new ReviewWithParticipationDto(original, participation)));
        given(reviewCategoryRepository.saveAll(any())).willAnswer(inv -> inv.getArgument(0));

        // when
        ReviewResponseDTO.Info result = reviewService.updateReview(100L, request);

        // then
        verify(reviewCategoryRepository).deleteByReviewId(100L);
        ArgumentCaptor<List<ReviewCategory>> captor = ArgumentCaptor.forClass(List.class);
        verify(reviewCategoryRepository).saveAll(captor.capture());
        assertEquals(tags, captor.getValue().stream().map(ReviewCategory::getTag).toList());
        assertEquals(tags, result.getTags());
        assertTrue(result.getDisliked());
        assertFalse(result.getLiked());
    }

    @Test
    @DisplayName("리뷰 상세 조회 - 저장된 추천·비추천 태그가 섞여 있어도 모두 이름 그대로 돌려준다 (#133)")
    void getReview_MixedTags_ReturnedAsIs() {
        // given
        given(userRepository.findById(1L)).willReturn(Optional.of(testUser));
        Review review = Review.builder().id(100L).user(testUser).marker(testMarker).content("내용")
                .liked(true).disliked(false).pictures(new ArrayList<>()).categories(new ArrayList<>()).build();
        com.eatall.backend.domain.mapping.MapParticipation participation = com.eatall.backend.domain.mapping.MapParticipation.builder().build();
        given(reviewRepository.findByIdWithUserParticipation(100L, 1L)).willReturn(Optional.of(new ReviewWithParticipationDto(review, participation)));
        given(reviewCategoryRepository.findByReviewId(100L)).willReturn(List.of(
                ReviewCategory.builder().review(review).tag(ReviewTag.GOOD_ATMOSPHERE).build(),
                ReviewCategory.builder().review(review).tag(ReviewTag.LARGE_FOOD_QUANTITY).build(),
                ReviewCategory.builder().review(review).tag(ReviewTag.REASONABLE_PRICE).build(),
                ReviewCategory.builder().review(review).tag(ReviewTag.LONG_COOKING_TIME).build()));
        given(reviewPictureRepository.findByReviewIdOrderById(100L)).willReturn(List.of());

        // when
        ReviewResponseDTO.Info result = reviewService.getReview(100L);

        // then
        assertEquals(List.of(ReviewTag.GOOD_ATMOSPHERE, ReviewTag.LARGE_FOOD_QUANTITY,
                ReviewTag.REASONABLE_PRICE, ReviewTag.LONG_COOKING_TIME), result.getTags());
    }
}
