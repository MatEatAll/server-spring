package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.validator.MapValidator;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #185 삭제된 마커 목록: 지도 id·이름, 지금 남아 있는 리뷰 수를 채우고
 * 리뷰 수는 마커 수와 관계없이 한 번에 집계한다(항목마다 조회하지 않음).
 * 목록은 복구 권한과 같은 기준(내가 ALL 권한인 지도)으로 조회한다(2회차).
 */
@ExtendWith(MockitoExtension.class)
class 삭제된_마커_목록_테스트 {

    @InjectMocks
    private MarkerService markerService;

    @Mock
    private UserRepository userRepository;
    @Mock
    private MapRepository mapRepository;
    @Mock
    private MarkerRepository markerRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private MapValidator mapValidator;
    @Mock
    private FcmService fcmService;

    private final User me = User.builder().id(1L).nickname("me").roleName(RoleType.ROLE_USER).build();

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(userId, null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    @DisplayName("삭제된 마커마다 지도 id·이름과 리뷰 수를 채우고, 집계에 없는 마커는 0, 리뷰 수 집계는 한 번만 한다")
    @Test
    void 지도_정보와_리뷰_수를_일괄_집계로_채운다() {
        // given
        setAuthenticatedUserId(1L);
        given(userRepository.findById(1L)).willReturn(Optional.of(me));

        Map lunch = Map.builder().id(7L).title("회사 점심 지도").build();
        Map dinner = Map.builder().id(8L).title("저녁 지도").build();
        LocalDateTime deletedAt = LocalDateTime.of(2026, 12, 27, 20, 45, 10);
        Marker a = deletedMarker(10L, lunch, deletedAt, FoodType.CAFE);
        Marker b = deletedMarker(11L, lunch, deletedAt, FoodType.SEAFOOD);
        Marker c = deletedMarker(12L, dinner, deletedAt, FoodType.KOREAN);

        given(markerRepository.findDeletedInMapsWithAuthorityWithinRetentionPeriod(eq(1L), eq(MapAuthority.ALL), any(LocalDateTime.class)))
                .willReturn(List.of(a, b, c));
        // 마커 12는 리뷰가 모두 지워져 집계 결과에 없음 → 0
        given(markerRepository.countReviewsByMarkerIds(List.of(10L, 11L, 12L)))
                .willReturn(List.of(count(10L, 3L), count(11L, 1L)));

        // when
        List<MarkerResponseDTO.DeletedInfo> result = markerService.getMyDeletedMarkers();

        // then
        assertThat(result)
                .extracting(MarkerResponseDTO.DeletedInfo::getMarkerId,
                        MarkerResponseDTO.DeletedInfo::getMapId,
                        MarkerResponseDTO.DeletedInfo::getMapTitle,
                        MarkerResponseDTO.DeletedInfo::getReviewCount,
                        MarkerResponseDTO.DeletedInfo::getDeletionReason,
                        MarkerResponseDTO.DeletedInfo::getFoodCategory)
                .containsExactly(
                        tuple(10L, 7L, "회사 점심 지도", 3L, null, FoodType.CAFE),
                        tuple(11L, 7L, "회사 점심 지도", 1L, null, FoodType.SEAFOOD),
                        tuple(12L, 8L, "저녁 지도", 0L, null, FoodType.KOREAN));
        assertThat(result.get(0).getRestorableUntil()).isEqualTo(deletedAt.plusDays(30));

        // 목록 기준: 복구와 같은 ALL 권한으로, 로그인 사용자 id로 한 번 조회
        verify(markerRepository, times(1))
                .findDeletedInMapsWithAuthorityWithinRetentionPeriod(eq(1L), eq(MapAuthority.ALL), any(LocalDateTime.class));

        // N+1 재발 방지: 일괄 집계 1회, 단건 집계는 호출하지 않음
        verify(markerRepository, times(1)).countReviewsByMarkerIds(anyList());
        verify(markerRepository, never()).countReviewsByMarkerId(anyLong());
    }

    @DisplayName("#193 음식 종류가 없는 삭제 마커는 foodCategory가 null이고 나머지 칸은 그대로 채운다")
    @Test
    void 음식_종류가_없으면_foodCategory는_null이다() {
        // given
        setAuthenticatedUserId(1L);
        given(userRepository.findById(1L)).willReturn(Optional.of(me));

        Map lunch = Map.builder().id(7L).title("회사 점심 지도").build();
        LocalDateTime deletedAt = LocalDateTime.of(2026, 12, 27, 20, 45, 10);
        Marker noCategory = deletedMarker(20L, lunch, deletedAt, null);

        given(markerRepository.findDeletedInMapsWithAuthorityWithinRetentionPeriod(eq(1L), eq(MapAuthority.ALL), any(LocalDateTime.class)))
                .willReturn(List.of(noCategory));
        given(markerRepository.countReviewsByMarkerIds(List.of(20L)))
                .willReturn(List.of(count(20L, 2L)));

        // when
        List<MarkerResponseDTO.DeletedInfo> result = markerService.getMyDeletedMarkers();

        // then
        assertThat(result).hasSize(1);
        MarkerResponseDTO.DeletedInfo info = result.get(0);
        assertThat(info.getFoodCategory()).isNull();
        assertThat(info.getMarkerId()).isEqualTo(20L);
        assertThat(info.getMarkerName()).isEqualTo("마커20");
        assertThat(info.getRoadAddress()).isEqualTo("주소20");
        assertThat(info.getMapId()).isEqualTo(7L);
        assertThat(info.getMapTitle()).isEqualTo("회사 점심 지도");
        assertThat(info.getReviewCount()).isEqualTo(2L);
        assertThat(info.getDeletedAt()).isEqualTo(deletedAt);

        // 쿼리 수는 그대로: 일괄 집계 1회, 단건 집계 0회
        verify(markerRepository, times(1)).countReviewsByMarkerIds(anyList());
        verify(markerRepository, never()).countReviewsByMarkerId(anyLong());
    }

    @DisplayName("삭제된 마커가 없으면 리뷰 수 집계를 부르지 않고 빈 목록을 준다")
    @Test
    void 빈_목록이면_집계를_생략한다() {
        // given
        setAuthenticatedUserId(1L);
        given(userRepository.findById(1L)).willReturn(Optional.of(me));
        given(markerRepository.findDeletedInMapsWithAuthorityWithinRetentionPeriod(eq(1L), eq(MapAuthority.ALL), any(LocalDateTime.class)))
                .willReturn(List.of());

        // when
        List<MarkerResponseDTO.DeletedInfo> result = markerService.getMyDeletedMarkers();

        // then
        assertThat(result).isEmpty();
        verify(markerRepository, never()).countReviewsByMarkerIds(anyList());
        verify(markerRepository, never()).countReviewsByMarkerId(anyLong());
    }

    private Marker deletedMarker(Long id, Map map, LocalDateTime deletedAt, FoodType foodCategory) {
        return Marker.builder()
                .id(id)
                .map(map)
                .user(me)
                .name("마커" + id)
                .foodCategory(foodCategory)
                .roadAddress("주소" + id)
                .isDeleted(true)
                .deletedAt(deletedAt)
                .build();
    }

    private static MarkerRepository.MarkerReviewCount count(Long markerId, Long reviewCount) {
        return new MarkerRepository.MarkerReviewCount() {
            @Override
            public Long getMarkerId() {
                return markerId;
            }

            @Override
            public Long getReviewCount() {
                return reviewCount;
            }
        };
    }
}
