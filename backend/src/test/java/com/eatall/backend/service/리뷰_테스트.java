package com.eatall.backend.service;

import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.*;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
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
}
