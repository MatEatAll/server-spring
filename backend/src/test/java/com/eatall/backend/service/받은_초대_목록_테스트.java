package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.*;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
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
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * #177 받은 초대 목록 조회(GET /api/map/invitations/received) 서비스 로직과 초대 알림 data 전달
 */
@ExtendWith(MockitoExtension.class)
class 받은_초대_목록_테스트 {

    private static final Long ME = 2L;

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
    @Mock
    private FcmService fcmService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @DisplayName("받은 PENDING 초대를 지도·초대한 사람·집계와 함께 돌려준다 (집계 없는 지도는 0)")
    @Test
    void 받은_초대_목록_변환() {
        setAuthenticatedUserId(ME);
        User inviter = User.builder().id(1L).nickname("민지").customImageType(ImageType.CAT).roleName(RoleType.ROLE_USER).build();
        User me = User.builder().id(ME).nickname("나").roleName(RoleType.ROLE_USER).build();
        Map mapA = Map.builder().id(10L).title("성수 맛집").description("주말 모임용").build();
        Map mapB = Map.builder().id(11L).title("빈 지도").description("").build();
        LocalDateTime invitedAt = LocalDateTime.of(2026, 12, 26, 17, 56, 3);
        MapInvitation invitationA = invitation(31L, mapA, inviter, me, invitedAt);
        MapInvitation invitationB = invitation(30L, mapB, inviter, me, invitedAt.minusDays(1));

        given(mapInvitationRepository.findReceivedInvitations(ME, InvitationStatus.PENDING))
                .willReturn(List.of(invitationA, invitationB));
        given(mapParticipationRepository.countMapStatsByMapIds(List.of(10L, 11L)))
                .willReturn(List.of(stats(10L, 8L, 3L)));

        MapResponseDTO.ReceivedInvitations result = mapService.searchReceivedInvitations();

        assertThat(result.getInvitations()).hasSize(2);
        MapResponseDTO.ReceivedInvitation first = result.getInvitations().get(0);
        assertThat(first.getMapInvitationId()).isEqualTo(31L);
        assertThat(first.getMapId()).isEqualTo(10L);
        assertThat(first.getTitle()).isEqualTo("성수 맛집");
        assertThat(first.getDescription()).isEqualTo("주말 모임용");
        assertThat(first.getMarkerCount()).isEqualTo(8L);
        assertThat(first.getParticipantCount()).isEqualTo(3L);
        assertThat(first.getInviterId()).isEqualTo(1L);
        assertThat(first.getInviterNickname()).isEqualTo("민지");
        assertThat(first.getInviterProfileImage().getImageSource()).isEqualTo(ProfileImageType.CUSTOM);
        assertThat(first.getInviterProfileImage().getCustomImageType()).isEqualTo(ImageType.CAT);
        assertThat(first.getInvitedAt()).isEqualTo(invitedAt);

        MapResponseDTO.ReceivedInvitation second = result.getInvitations().get(1);
        assertThat(second.getMapInvitationId()).isEqualTo(30L);
        assertThat(second.getMarkerCount()).isZero();
        assertThat(second.getParticipantCount()).isZero();
    }

    @DisplayName("받은 초대가 없으면 빈 목록이고 집계 쿼리를 부르지 않는다")
    @Test
    void 받은_초대_없음() {
        setAuthenticatedUserId(ME);
        given(mapInvitationRepository.findReceivedInvitations(ME, InvitationStatus.PENDING)).willReturn(List.of());

        MapResponseDTO.ReceivedInvitations result = mapService.searchReceivedInvitations();

        assertThat(result.getInvitations()).isEmpty();
        verify(mapParticipationRepository, never()).countMapStatsByMapIds(anyList());
    }

    @DisplayName("초대 알림에 data inviterNickname·mapName을 넘긴다")
    @Test
    void 초대_알림_추가_data_전달() {
        User owner = User.builder().id(1L).nickname("민지").roleName(RoleType.ROLE_USER).build();
        User invitee = User.builder().id(ME).nickname("나").roleName(RoleType.ROLE_USER).build();
        Map map = Map.builder().id(10L).title("성수 맛집").description("").build();
        setAuthenticatedUserId(owner.getId());

        given(userRepository.findById(owner.getId())).willReturn(Optional.of(owner));
        given(userRepository.findById(ME)).willReturn(Optional.of(invitee));
        given(mapRepository.findById(10L)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndUserId(10L, owner.getId())).willReturn(Optional.of(
                MapParticipation.builder().map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build()));
        given(mapParticipationRepository.existsByMapIdAndUserId(10L, ME)).willReturn(false);
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(10L, owner.getId(), ME)).willReturn(Optional.empty());

        MapRequestDTO.Invite request = new MapRequestDTO.Invite();
        ReflectionTestUtils.setField(request, "userIds", List.of(ME));

        mapService.inviteUsers(request, 10L);

        verify(fcmService).sendToUser(
                eq(NotificationType.MAP_INVITATION),
                eq(invitee),
                eq("민지"),
                eq("성수 맛집"),
                any(),
                eq(java.util.Map.of("inviterNickname", "민지", "mapName", "성수 맛집")));
    }

    private static MapInvitation invitation(Long id, Map map, User sender, User receiver, LocalDateTime createdAt) {
        MapInvitation invitation = MapInvitation.builder()
                .id(id)
                .map(map)
                .sender(sender)
                .receiver(receiver)
                .status(InvitationStatus.PENDING)
                .build();
        ReflectionTestUtils.setField(invitation, "createdAt", createdAt);
        return invitation;
    }

    private static MapParticipationRepository.MapStats stats(Long mapId, Long markerCount, Long participantCount) {
        return new MapParticipationRepository.MapStats() {
            @Override
            public Long getMapId() { return mapId; }
            @Override
            public Long getMarkerCount() { return markerCount; }
            @Override
            public Long getParticipantCount() { return participantCount; }
        };
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(userId.toString(), null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }
}
