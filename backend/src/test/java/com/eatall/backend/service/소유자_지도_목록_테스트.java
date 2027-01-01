package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.*;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #136 특정 소유자의 지도 목록 조회 (GET /api/map/owners/{ownerId}/maps)
 */
@ExtendWith(MockitoExtension.class)
class 소유자_지도_목록_테스트 {

    private static final Long VIEWER_ID = 1L;
    private static final Long OWNER_ID = 2L;

    @InjectMocks
    private MapService mapService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private MapRepository mapRepository;

    @Mock
    private MapParticipationRepository mapParticipationRepository;

    @Mock
    private MapInvitationRepository mapInvitationRepository;

    private User viewer;
    private User owner;

    @BeforeEach
    void setUp() {
        viewer = User.builder()
                .id(VIEWER_ID)
                .nickname("viewer")
                .email("viewer@test.com")
                .roleName(RoleType.ROLE_USER)
                .build();

        owner = User.builder()
                .id(OWNER_ID)
                .nickname("맛집탐험가")
                .email("owner@test.com")
                .profileImage("https://example.com/owner.png")
                .roleName(RoleType.ROLE_USER)
                .build();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(userId.toString(), null, Collections.emptyList());
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
    }

    private Map mapOf(Long id, String title, LocalDateTime createdAt) {
        Map map = Map.builder()
                .id(id)
                .title(title)
                .description(title + " 설명")
                .group_category(GroupCategory.FRIENDS)
                .location_category(PlaceCategory.NEIGHBORHOOD)
                .default_authority(MapAuthority.READ)
                .build();
        ReflectionTestUtils.setField(map, "createdAt", createdAt);
        return map;
    }

    private MapParticipationRepository.MapStats statsOf(Long mapId, long markerCount, long participantCount) {
        return new MapParticipationRepository.MapStats() {
            @Override public Long getMapId() { return mapId; }
            @Override public Long getMarkerCount() { return markerCount; }
            @Override public Long getParticipantCount() { return participantCount; }
        };
    }

    private MapParticipation participationOf(Map map, User user, MapRole role) {
        return MapParticipation.builder()
                .map(map)
                .user(user)
                .authority(MapAuthority.READ)
                .role(role)
                .build();
    }

    private MapInvitation requestOf(Map map, InvitationStatus status) {
        return MapInvitation.builder()
                .map(map)
                .sender(viewer)
                .receiver(owner)
                .status(status)
                .build();
    }

    @DisplayName("소유자가 OWNER인 지도만 최신 생성 순으로, 소유자 정보와 지도 필드를 함께 돌려준다")
    @Test
    void 소유자_지도_목록_조회_성공_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        Map newer = mapOf(31L, "성수 카페 지도", LocalDateTime.of(2026, 11, 30, 12, 0));
        Map older = mapOf(27L, "회사 근처 점심", LocalDateTime.of(2026, 10, 2, 9, 0));
        newer.updateThumbnailUrl("/api/reviews/images/map_newer.jpg");
        List<Long> mapIds = List.of(31L, 27L);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        // 리포지토리가 OWNER 역할 + 찾기를 켠 지도만, 최신 생성 순으로 돌려준다 (MEMBER로만 참여한 지도·꺼진 지도는 쿼리에서 제외, #221)
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER)).willReturn(List.of(newer, older));
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds))
                .willReturn(List.of(statsOf(31L, 14L, 3L), statsOf(27L, 8L, 5L)));
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(VIEWER_ID, mapIds)).willReturn(List.of());
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(VIEWER_ID, OWNER_ID, mapIds)).willReturn(List.of());

        MapResponseDTO.OwnerMaps result = mapService.searchOwnerMaps(OWNER_ID);

        // 머리: 소유자 정보
        Assertions.assertEquals(OWNER_ID, result.getOwnerId());
        Assertions.assertEquals("맛집탐험가", result.getNickname());
        Assertions.assertEquals(ProfileImageType.UPLOADED, result.getProfileImage().getImageSource());
        Assertions.assertEquals("https://example.com/owner.png", result.getProfileImage().getProfileImageUrl());

        // 목록: 최신 생성 순 유지
        Assertions.assertEquals(2, result.getMaps().size());
        MapResponseDTO.OwnerMap first = result.getMaps().get(0);
        Assertions.assertEquals(31L, first.getMapId());
        Assertions.assertEquals("성수 카페 지도", first.getTitle());
        // #221: 남의 지도 목록에서는 설명을 빼 달라는 요청 → 필드는 두고 값만 null
        Assertions.assertNull(first.getDescription());
        Assertions.assertEquals(14L, first.getMarkerCount());
        Assertions.assertEquals(3L, first.getParticipantCount());
        Assertions.assertEquals(GroupCategory.FRIENDS, first.getGroupCategory());
        Assertions.assertEquals(PlaceCategory.NEIGHBORHOOD, first.getPlaceCategory());
        Assertions.assertEquals("2026.11.30", first.getCreatedAt());
        Assertions.assertFalse(first.isJoined());
        Assertions.assertEquals(MapJoinRequestStatus.NONE, first.getRequestStatus());
        // #221: 찾기를 켠 지도만 이 목록에 나오므로 사진 주소를 준다 (#209에서는 null)
        Assertions.assertEquals("/api/reviews/images/map_newer.jpg", first.getThumbnailUrl());
        Assertions.assertNull(result.getMaps().get(1).getThumbnailUrl());

        MapResponseDTO.OwnerMap second = result.getMaps().get(1);
        Assertions.assertEquals(27L, second.getMapId());
        Assertions.assertEquals(8L, second.getMarkerCount());
        Assertions.assertEquals(5L, second.getParticipantCount());
        Assertions.assertEquals("2026.10.02", second.getCreatedAt());

        // OWNER 역할로만 조회한다
        verify(mapRepository, times(1)).findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER);
        verify(mapRepository, never()).findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.MEMBER);
    }

    @DisplayName("joined는 조회자가 참여 중인 지도만 true, requestStatus는 조회자→소유자 참여 요청 상태를 반영한다 (참여 중 / 요청 PENDING / 요청 없음)")
    @Test
    void 소유자_지도_참여상태_요청상태_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        Map joinedMap = mapOf(10L, "참여 중인 지도", LocalDateTime.of(2026, 12, 3, 0, 0));
        Map pendingMap = mapOf(11L, "요청 보낸 지도", LocalDateTime.of(2026, 12, 2, 0, 0));
        Map noneMap = mapOf(12L, "처음 보는 지도", LocalDateTime.of(2026, 12, 1, 0, 0));
        List<Long> mapIds = List.of(10L, 11L, 12L);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER))
                .willReturn(List.of(joinedMap, pendingMap, noneMap));
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds)).willReturn(List.of());
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(VIEWER_ID, mapIds))
                .willReturn(List.of(participationOf(joinedMap, viewer, MapRole.MEMBER)));
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(VIEWER_ID, OWNER_ID, mapIds))
                .willReturn(List.of(requestOf(pendingMap, InvitationStatus.PENDING)));

        List<MapResponseDTO.OwnerMap> maps = mapService.searchOwnerMaps(OWNER_ID).getMaps();

        Assertions.assertEquals(3, maps.size());

        // 참여 중
        Assertions.assertEquals(10L, maps.get(0).getMapId());
        Assertions.assertTrue(maps.get(0).isJoined());
        Assertions.assertEquals(MapJoinRequestStatus.NONE, maps.get(0).getRequestStatus());

        // 요청 PENDING
        Assertions.assertEquals(11L, maps.get(1).getMapId());
        Assertions.assertFalse(maps.get(1).isJoined());
        Assertions.assertEquals(MapJoinRequestStatus.PENDING, maps.get(1).getRequestStatus());

        // 요청 없음
        Assertions.assertEquals(12L, maps.get(2).getMapId());
        Assertions.assertFalse(maps.get(2).isJoined());
        Assertions.assertEquals(MapJoinRequestStatus.NONE, maps.get(2).getRequestStatus());

        // 집계가 없는 지도는 0으로
        Assertions.assertEquals(0L, maps.get(2).getMarkerCount());
        Assertions.assertEquals(0L, maps.get(2).getParticipantCount());
    }

    @DisplayName("참여 요청이 수락·거절된 지도는 requestStatus가 ACCEPTED·DECLINED다")
    @Test
    void 소유자_지도_요청상태_수락_거절_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        Map acceptedMap = mapOf(20L, "수락된 지도", LocalDateTime.of(2026, 12, 2, 0, 0));
        Map declinedMap = mapOf(21L, "거절된 지도", LocalDateTime.of(2026, 12, 1, 0, 0));
        List<Long> mapIds = List.of(20L, 21L);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER))
                .willReturn(List.of(acceptedMap, declinedMap));
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds)).willReturn(List.of());
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(VIEWER_ID, mapIds)).willReturn(List.of());
        // #221: 거절은 24시간 안일 때만 DECLINED로 보인다 → 방금 거절된 기록으로 준비
        MapInvitation declined = requestOf(declinedMap, InvitationStatus.DECLINED);
        LocalDateTime declinedAt = LocalDateTime.now().minusMinutes(5);
        ReflectionTestUtils.setField(declined, "updatedAt", declinedAt);
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(VIEWER_ID, OWNER_ID, mapIds))
                .willReturn(List.of(
                        requestOf(acceptedMap, InvitationStatus.ACCEPTED),
                        declined));

        List<MapResponseDTO.OwnerMap> maps = mapService.searchOwnerMaps(OWNER_ID).getMaps();

        Assertions.assertEquals(MapJoinRequestStatus.ACCEPTED, maps.get(0).getRequestStatus());
        Assertions.assertNull(maps.get(0).getRequestRetryAvailableAt());
        Assertions.assertEquals(MapJoinRequestStatus.DECLINED, maps.get(1).getRequestStatus());
        Assertions.assertEquals(declinedAt.plusHours(24), maps.get(1).getRequestRetryAvailableAt());
    }

    @DisplayName("#221 거절된 지 24시간이 지났거나 거절 시각이 없는 기록은 requestStatus NONE, requestRetryAvailableAt null")
    @Test
    void 소유자_지도_요청상태_거절_하루_지나면_NONE_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        Map oldDeclinedMap = mapOf(22L, "어제 거절된 지도", LocalDateTime.of(2026, 12, 2, 0, 0));
        Map noTimeMap = mapOf(23L, "시각 없는 거절 지도", LocalDateTime.of(2026, 12, 1, 0, 0));
        List<Long> mapIds = List.of(22L, 23L);
        MapInvitation oldDeclined = requestOf(oldDeclinedMap, InvitationStatus.DECLINED);
        ReflectionTestUtils.setField(oldDeclined, "updatedAt", LocalDateTime.now().minusHours(25));

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER))
                .willReturn(List.of(oldDeclinedMap, noTimeMap));
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds)).willReturn(List.of());
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(VIEWER_ID, mapIds)).willReturn(List.of());
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(VIEWER_ID, OWNER_ID, mapIds))
                .willReturn(List.of(oldDeclined, requestOf(noTimeMap, InvitationStatus.DECLINED)));

        List<MapResponseDTO.OwnerMap> maps = mapService.searchOwnerMaps(OWNER_ID).getMaps();

        Assertions.assertEquals(MapJoinRequestStatus.NONE, maps.get(0).getRequestStatus());
        Assertions.assertNull(maps.get(0).getRequestRetryAvailableAt());
        Assertions.assertEquals(MapJoinRequestStatus.NONE, maps.get(1).getRequestStatus());
        Assertions.assertNull(maps.get(1).getRequestRetryAvailableAt());
    }

    @DisplayName("비로그인 사용자가 조회하면 USER400-4로 거절하고 아무것도 조회하지 않는다")
    @Test
    void 소유자_지도_목록_비로그인_예외_테스트() {
        SecurityContextHolder.clearContext();

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> mapService.searchOwnerMaps(OWNER_ID));

        Assertions.assertEquals(ErrorStatus.USER_NOT_AUTHORIZED.getReason().getCode(), exception.getErrorReason().getCode());
        Assertions.assertEquals("USER400-4", exception.getErrorReason().getCode());
        verify(userRepository, never()).findById(anyLong());
        verify(mapRepository, never()).findDiscoverableMapsByOwnerLatestFirst(anyLong(), any());
    }

    @DisplayName("없는 ownerId로 조회하면 USER400-1로 거절한다")
    @Test
    void 소유자_지도_목록_없는_사용자_예외_테스트() {
        setAuthenticatedUserId(VIEWER_ID);
        Long notExistingOwnerId = 99999L;

        given(userRepository.findById(notExistingOwnerId)).willReturn(Optional.empty());

        UserExceptionHandler exception = Assertions.assertThrows(UserExceptionHandler.class,
                () -> mapService.searchOwnerMaps(notExistingOwnerId));

        Assertions.assertEquals(ErrorStatus.USER_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        Assertions.assertEquals("USER400-1", exception.getErrorReason().getCode());
        verify(mapRepository, never()).findDiscoverableMapsByOwnerLatestFirst(anyLong(), any());
    }

    @DisplayName("소유한 지도가 없는 사용자는 성공 + 빈 목록이고, 집계·참여·요청 조회를 하지 않는다")
    @Test
    void 소유자_지도_목록_빈_목록_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER)).willReturn(List.of());

        MapResponseDTO.OwnerMaps result = mapService.searchOwnerMaps(OWNER_ID);

        Assertions.assertEquals(OWNER_ID, result.getOwnerId());
        Assertions.assertEquals("맛집탐험가", result.getNickname());
        Assertions.assertNotNull(result.getMaps());
        Assertions.assertTrue(result.getMaps().isEmpty());
        verify(mapParticipationRepository, never()).countMapStatsByMapIds(anyList());
        verify(mapParticipationRepository, never()).findAllByUserIdAndMapIdIn(anyLong(), anyList());
        verify(mapInvitationRepository, never()).findAllBySenderIdAndReceiverIdAndMapIdIn(anyLong(), anyLong(), anyList());
    }

    @DisplayName("지도가 여러 개여도 소유 지도·집계·참여 여부·요청 상태 조회는 각각 한 번씩만 한다")
    @Test
    void 소유자_지도_목록_조회_횟수_테스트() {
        setAuthenticatedUserId(VIEWER_ID);

        List<Map> ownedMaps = List.of(
                mapOf(1L, "지도1", LocalDateTime.of(2026, 12, 5, 0, 0)),
                mapOf(2L, "지도2", LocalDateTime.of(2026, 12, 4, 0, 0)),
                mapOf(3L, "지도3", LocalDateTime.of(2026, 12, 3, 0, 0)),
                mapOf(4L, "지도4", LocalDateTime.of(2026, 12, 2, 0, 0)),
                mapOf(5L, "지도5", LocalDateTime.of(2026, 12, 1, 0, 0)));
        List<Long> mapIds = List.of(1L, 2L, 3L, 4L, 5L);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER)).willReturn(ownedMaps);
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds)).willReturn(List.of());
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(VIEWER_ID, mapIds)).willReturn(List.of());
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(VIEWER_ID, OWNER_ID, mapIds)).willReturn(List.of());

        Assertions.assertEquals(5, mapService.searchOwnerMaps(OWNER_ID).getMaps().size());

        verify(userRepository, times(1)).findById(anyLong());
        verify(mapRepository, times(1)).findDiscoverableMapsByOwnerLatestFirst(anyLong(), any());
        verify(mapParticipationRepository, times(1)).countMapStatsByMapIds(anyList());
        verify(mapParticipationRepository, times(1)).findAllByUserIdAndMapIdIn(anyLong(), anyList());
        verify(mapInvitationRepository, times(1)).findAllBySenderIdAndReceiverIdAndMapIdIn(anyLong(), anyLong(), anyList());
        // 지도별 개별 조회를 하지 않는다
        verify(mapParticipationRepository, never()).existsByMapIdAndUserId(anyLong(), anyLong());
        verify(mapParticipationRepository, never()).findByMapIdAndUserId(anyLong(), anyLong());
        verify(mapInvitationRepository, never()).existsByMapIdAndSenderIdAndReceiverId(anyLong(), anyLong(), anyLong());
    }

    @DisplayName("본인 ownerId로 조회하면 자기 지도는 모두 joined가 true다")
    @Test
    void 소유자_지도_목록_본인_조회_테스트() {
        setAuthenticatedUserId(OWNER_ID);

        Map myMap = mapOf(40L, "내 지도", LocalDateTime.of(2026, 12, 1, 0, 0));
        List<Long> mapIds = List.of(40L);

        given(userRepository.findById(OWNER_ID)).willReturn(Optional.of(owner));
        given(mapRepository.findDiscoverableMapsByOwnerLatestFirst(OWNER_ID, MapRole.OWNER)).willReturn(List.of(myMap));
        given(mapParticipationRepository.countMapStatsByMapIds(mapIds)).willReturn(List.of(statsOf(40L, 2L, 1L)));
        given(mapParticipationRepository.findAllByUserIdAndMapIdIn(OWNER_ID, mapIds))
                .willReturn(List.of(participationOf(myMap, owner, MapRole.OWNER)));
        given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(OWNER_ID, OWNER_ID, mapIds)).willReturn(List.of());

        MapResponseDTO.OwnerMap map = mapService.searchOwnerMaps(OWNER_ID).getMaps().get(0);

        Assertions.assertTrue(map.isJoined());
        Assertions.assertEquals(MapJoinRequestStatus.NONE, map.getRequestStatus());
    }

    @DisplayName("참여 요청 상태 변환: 요청 없음은 NONE, 나머지는 같은 이름")
    @Test
    void 참여_요청_상태_변환_테스트() {
        Assertions.assertEquals(MapJoinRequestStatus.NONE, MapJoinRequestStatus.from(null));
        Assertions.assertEquals(MapJoinRequestStatus.PENDING, MapJoinRequestStatus.from(InvitationStatus.PENDING));
        Assertions.assertEquals(MapJoinRequestStatus.ACCEPTED, MapJoinRequestStatus.from(InvitationStatus.ACCEPTED));
        Assertions.assertEquals(MapJoinRequestStatus.DECLINED, MapJoinRequestStatus.from(InvitationStatus.DECLINED));
    }
}
