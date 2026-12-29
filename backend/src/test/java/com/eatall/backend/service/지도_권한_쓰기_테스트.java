package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.GeneralException;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.domain.dto.projection.MapWithParticipationDto;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.ReviewCategoryRepository;
import com.eatall.backend.repository.ReviewPictureRepository;
import com.eatall.backend.repository.ReviewRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.validator.MapValidator;
import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #190 지도 권한별 마커 등록·리뷰 작성
 * READ 멤버는 MAP400-2(MAP_FORBIDDEN_AUTHORITY)로 거절되고 저장·알림이 없다. EDIT·ALL은 지금처럼 성공한다.
 * authority가 비어 있는 예전 참여 행은 #190 이전처럼 허용한다(작성자 요청: 갑자기 막히지 않도록).
 * MapValidator는 목이 아닌 실제 객체(@Spy)를 쓴다(다른 서비스 테스트는 목이라 권한 검사가 실행되지 않음).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("지도 권한별 마커 등록·리뷰 작성 (#190)")
class 지도_권한_쓰기_테스트 {

    @InjectMocks
    private MarkerService markerService;
    @InjectMocks
    private ReviewService reviewService;

    @Mock
    private UserRepository userRepository;
    @Mock
    private MapRepository mapRepository;
    @Mock
    private MarkerRepository markerRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private NaverSearchService naverSearchService;
    @Mock
    private ReviewRepository reviewRepository;
    @Mock
    private ReviewCategoryRepository reviewCategoryRepository;
    @Mock
    private ReviewPictureRepository reviewPictureRepository;
    @Mock
    private FileService fileService;
    @Mock
    private FcmService fcmService;
    @Spy
    private MapValidator mapValidator = new MapValidator();

    private static final Long USER_ID = 4L;
    private static final Long MAP_ID = 96L;
    private static final Long MARKER_ID = 10L;

    private User member;
    private Map map;
    private Marker marker;

    @BeforeEach
    void setUp() {
        member = User.builder().id(USER_ID).nickname("member").roleName(RoleType.ROLE_USER).build();
        map = Map.builder().id(MAP_ID).title("권한 지도").build();
        marker = Marker.builder().id(MARKER_ID).name("테스트 식당").map(map).build();
        setAuthenticatedUserId(USER_ID);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ---- 마커 등록 ----

    @Test
    @DisplayName("READ 멤버의 마커 등록은 MAP400-2로 거절되고 마커를 저장하지 않는다")
    void READ_멤버_마커_등록_거절() {
        givenMapParticipation(MapAuthority.READ);

        MapParticipationExceptionHandler e = assertThrows(MapParticipationExceptionHandler.class,
                () -> markerService.createMarker(markerRequest()));

        assertErrorCode(e, ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
        verify(markerRepository, never()).save(any(Marker.class));
        verify(markerRepository, never()).findActiveNamesByMapIdAndRoadAddress(anyLong(), any());
        verifyNoInteractions(fcmService);
    }

    @ParameterizedTest(name = "{0} 멤버")
    @EnumSource(value = MapAuthority.class, names = {"EDIT", "ALL"})
    @DisplayName("EDIT·ALL 멤버의 마커 등록은 지금처럼 성공한다")
    void EDIT_ALL_멤버_마커_등록_성공(MapAuthority authority) {
        givenMapParticipation(authority);
        given(markerRepository.findActiveNamesByMapIdAndRoadAddress(MAP_ID, "서울시 강남구")).willReturn(List.of());

        assertNotNull(markerService.createMarker(markerRequest()));

        verify(markerRepository, times(1)).save(any(Marker.class));
    }

    @Test
    @DisplayName("권한 값이 비어 있는 예전 참여자의 마커 등록은 지금처럼 허용한다")
    void 권한_없는_예전_참여자_마커_등록_허용() {
        givenMapParticipation(null);
        given(markerRepository.findActiveNamesByMapIdAndRoadAddress(MAP_ID, "서울시 강남구")).willReturn(List.of());

        assertNotNull(markerService.createMarker(markerRequest()));

        verify(markerRepository, times(1)).save(any(Marker.class));
    }

    @Test
    @DisplayName("지도에 참여하지 않은 사용자의 마커 등록은 지금처럼 MAP403-1")
    void 비참여자_마커_등록_거절() {
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(member));
        given(mapRepository.findByIdWithUserParticipation(MAP_ID, USER_ID))
                .willReturn(Optional.of(new MapWithParticipationDto(map, null)));

        MapParticipationExceptionHandler e = assertThrows(MapParticipationExceptionHandler.class,
                () -> markerService.createMarker(markerRequest()));

        assertErrorCode(e, ErrorStatus.MAP_PARTICIPATION_NOT_FOUND);
        verify(markerRepository, never()).save(any(Marker.class));
    }

    // ---- 리뷰 작성 ----

    @Test
    @DisplayName("READ 멤버의 리뷰 작성은 MAP400-2로 거절되고 리뷰를 저장하지 않는다")
    void READ_멤버_리뷰_작성_거절() {
        givenMarkerParticipation(MapAuthority.READ);

        MapParticipationExceptionHandler e = assertThrows(MapParticipationExceptionHandler.class,
                () -> reviewService.createReview(reviewRequest()));

        assertErrorCode(e, ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
        verify(reviewRepository, never()).save(any(Review.class));
        verify(reviewCategoryRepository, never()).saveAll(any());
        verifyNoInteractions(fcmService);
    }

    @ParameterizedTest(name = "{0} 멤버")
    @EnumSource(value = MapAuthority.class, names = {"EDIT", "ALL"})
    @DisplayName("EDIT·ALL 멤버의 리뷰 작성은 지금처럼 성공한다")
    void EDIT_ALL_멤버_리뷰_작성_성공(MapAuthority authority) {
        givenMarkerParticipation(authority);
        givenReviewSaved();

        assertNotNull(reviewService.createReview(reviewRequest()));

        verify(reviewRepository, times(1)).save(any(Review.class));
    }

    @Test
    @DisplayName("권한 값이 비어 있는 예전 참여자의 리뷰 작성은 지금처럼 허용한다")
    void 권한_없는_예전_참여자_리뷰_작성_허용() {
        givenMarkerParticipation(null);
        givenReviewSaved();

        assertNotNull(reviewService.createReview(reviewRequest()));

        verify(reviewRepository, times(1)).save(any(Review.class));
    }

    @Test
    @DisplayName("지도에 참여하지 않은 사용자의 리뷰 작성은 지금처럼 MAP403-1")
    void 비참여자_리뷰_작성_거절() {
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(member));
        given(markerRepository.findActiveByIdWithUserParticipation(MARKER_ID, USER_ID))
                .willReturn(Optional.of(new MarkerWithParticipationDto(marker, null)));

        MapParticipationExceptionHandler e = assertThrows(MapParticipationExceptionHandler.class,
                () -> reviewService.createReview(reviewRequest()));

        assertErrorCode(e, ErrorStatus.MAP_PARTICIPATION_NOT_FOUND);
        verify(reviewRepository, never()).save(any(Review.class));
    }

    @Test
    @DisplayName("READ 멤버도 자기가 이미 쓴 리뷰는 지금처럼 삭제할 수 있다 (수정·삭제 규칙은 #190에서 바꾸지 않음)")
    void READ_멤버_자기_리뷰_삭제_유지() {
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(member));
        Review review = Review.builder().id(100L).marker(marker).user(member)
                .pictures(new ArrayList<>()).categories(new ArrayList<>()).build();
        given(reviewRepository.findByIdWithUserParticipation(100L, USER_ID))
                .willReturn(Optional.of(new ReviewWithParticipationDto(review, participation(MapAuthority.READ))));

        reviewService.deleteReview(100L);

        verify(reviewRepository, times(1)).delete(review);
    }

    // ---- helpers ----

    private void givenMapParticipation(MapAuthority authority) {
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(member));
        given(mapRepository.findByIdWithUserParticipation(MAP_ID, USER_ID))
                .willReturn(Optional.of(new MapWithParticipationDto(map, participation(authority))));
    }

    private void givenMarkerParticipation(MapAuthority authority) {
        given(userRepository.findById(USER_ID)).willReturn(Optional.of(member));
        given(markerRepository.findActiveByIdWithUserParticipation(MARKER_ID, USER_ID))
                .willReturn(Optional.of(new MarkerWithParticipationDto(marker, participation(authority))));
    }

    private void givenReviewSaved() {
        given(reviewRepository.save(any(Review.class))).willAnswer(invocation -> {
            Review saved = invocation.getArgument(0);
            return Review.builder().id(100L).marker(saved.getMarker()).user(saved.getUser())
                    .content(saved.getContent()).pictures(new ArrayList<>()).categories(new ArrayList<>()).build();
        });
    }

    private MapParticipation participation(MapAuthority authority) {
        return MapParticipation.builder()
                .id(1L).map(map).user(member).role(MapRole.MEMBER).authority(authority)
                .build();
    }

    private MarkerRequestDTO.Create markerRequest() {
        return MarkerRequestDTO.Create.builder()
                .mapId(MAP_ID)
                .title("치킨집")
                .category(FoodType.CHICKEN)
                .roadAddress("서울시 강남구")
                .mapx(1234567L)
                .mapy(7654321L)
                .build();
    }

    private ReviewRequestDTO.Create reviewRequest() {
        return ReviewRequestDTO.Create.builder()
                .markerId(MARKER_ID)
                .content("맛있어요")
                .liked(true)
                .disliked(false)
                .tags(List.of())
                .imageUrls(List.of())
                .build();
    }

    private void assertErrorCode(GeneralException e, ErrorStatus expected) {
        assertEquals(expected.getCode(), e.getErrorReason().getCode());
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }
}
