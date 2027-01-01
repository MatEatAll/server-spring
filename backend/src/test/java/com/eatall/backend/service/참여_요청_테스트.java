package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.GeneralException;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #198 외부 지도 참여 요청: 보내기 규칙(멤버·대기·거절 24시간·되살림), 요청·수락 알림, 반대 방향 정리, 취소
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("지도 참여 요청 (#198)")
class 참여_요청_테스트 {

    private static final Long MAP_ID = 100L;
    private static final Long REQUEST_ID = 31L;
    private static final Long INVITATION_ID = 32L;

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

    private final User owner = user(1L, "지도주인");
    private final User requester = user(2L, "먹보");
    private final Map map = Map.builder().id(MAP_ID).title("성수 맛집").description("설명").default_authority(MapAuthority.READ)
            .discoverable(true) // #221: 참여 요청은 찾기를 켠 지도에만 보낼 수 있다
            .build();

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ===== 보내기 규칙 =====

    @Test
    @DisplayName("기록이 없으면 새 참여 요청을 저장하고 소유자에게 MAP_JOIN_REQUEST 알림(eventId=요청 id, 추가 키 4개)을 보낸다")
    void 참여요청_소유자에게_MAP_JOIN_REQUEST_알림() {
        login(requester);
        givenMapAndOwner();
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, requester.getId(), owner.getId())).willReturn(Optional.empty());
        given(userRepository.findById(requester.getId())).willReturn(Optional.of(requester));
        given(mapInvitationRepository.save(any(MapInvitation.class))).willAnswer(invocation -> {
            MapInvitation saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", REQUEST_ID);
            return saved;
        });

        mapService.requestMapShare(MAP_ID);

        verify(mapInvitationRepository).save(any(MapInvitation.class));
        verify(fcmService).sendToUser(
                eq(NotificationType.MAP_JOIN_REQUEST),
                eq(owner),
                eq("먹보"),
                eq("성수 맛집"),
                eq(REQUEST_ID),
                eq(FcmService.extraData(
                        "requesterId", requester.getId(),
                        "requesterNickname", "먹보",
                        "mapId", MAP_ID,
                        "mapName", "성수 맛집")));
    }

    @Test
    @DisplayName("이미 참여 중(멤버)인 지도에 요청하면 MAP_PARTICIPANT400-2, 저장·알림 없음")
    void 멤버가_참여요청하면_MAP_PARTICIPANT400_2_저장_알림_없음() {
        login(requester);
        givenMapAndOwner();
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(true);

        assertCode(() -> mapService.requestMapShare(MAP_ID), ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS);
        verify(mapInvitationRepository, never()).save(any());
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("대기 중(PENDING) 요청이 있으면 MAP_INVITATION400-3, 알림 없음")
    void 대기중_요청이_있으면_MAP_INVITATION400_3() {
        login(requester);
        givenMapAndOwner();
        givenNotMember();
        MapInvitation existing = request(InvitationStatus.PENDING, LocalDateTime.now().minusDays(3));
        givenExisting(existing);

        assertCode(() -> mapService.requestMapShare(MAP_ID), ErrorStatus.MAP_INVITATION_ALREADY_EXISTS);
        assertThat(existing.getStatus()).isEqualTo(InvitationStatus.PENDING);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("거절된 지 24시간 안에 다시 요청하면 새 코드 MAP_INVITATION400-5, 기록은 DECLINED 그대로")
    void 거절_24시간_안_재요청_MAP_INVITATION400_5() {
        login(requester);
        givenMapAndOwner();
        givenNotMember();
        MapInvitation existing = request(InvitationStatus.DECLINED, LocalDateTime.now().minusHours(23));
        givenExisting(existing);

        assertCode(() -> mapService.requestMapShare(MAP_ID), ErrorStatus.MAP_JOIN_REQUEST_RETRY_TOO_SOON);
        assertThat(existing.getStatus()).isEqualTo(InvitationStatus.DECLINED);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("거절된 지 24시간이 지나면 같은 요청 기록을 PENDING으로 되살리고(새 행 없음) 같은 id로 알림을 보낸다")
    void 거절_24시간_뒤_재요청_같은_id_PENDING() {
        login(requester);
        givenMapAndOwner();
        givenNotMember();
        MapInvitation existing = request(InvitationStatus.DECLINED, LocalDateTime.now().minusHours(25));
        givenExisting(existing);

        mapService.requestMapShare(MAP_ID);

        assertThat(existing.getStatus()).isEqualTo(InvitationStatus.PENDING);
        verify(mapInvitationRepository, never()).save(any());
        verifyJoinRequestPush(REQUEST_ID);
    }

    @Test
    @DisplayName("거절 시각(updatedAt)이 비어 있는 옛 기록은 대기 없이 되살린다")
    void 거절_시각_없는_옛_기록은_바로_되살림() {
        login(requester);
        givenMapAndOwner();
        givenNotMember();
        MapInvitation existing = request(InvitationStatus.DECLINED, null);
        givenExisting(existing);

        mapService.requestMapShare(MAP_ID);

        assertThat(existing.getStatus()).isEqualTo(InvitationStatus.PENDING);
        verifyJoinRequestPush(REQUEST_ID);
    }

    @Test
    @DisplayName("수락 뒤 강퇴된(ACCEPTED, 지금 참여 안 함) 사용자는 대기 없이 같은 기록을 되살려 다시 요청한다")
    void 강퇴된_뒤_재요청_같은_id_PENDING() {
        login(requester);
        givenMapAndOwner();
        givenNotMember();
        MapInvitation existing = request(InvitationStatus.ACCEPTED, LocalDateTime.now().minusMinutes(5));
        givenExisting(existing);

        mapService.requestMapShare(MAP_ID);

        assertThat(existing.getStatus()).isEqualTo(InvitationStatus.PENDING);
        verify(mapInvitationRepository, never()).save(any());
        verifyJoinRequestPush(REQUEST_ID);
    }

    @Test
    @DisplayName("자기 지도에 요청하면 지금처럼 MAP_INVITATION400-4")
    void 자기_지도_요청은_MAP_INVITATION400_4() {
        login(owner);
        givenMapAndOwner();

        assertCode(() -> mapService.requestMapShare(MAP_ID), ErrorStatus.CANT_INVITE_SELF);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("#221 찾기 허용이 꺼진 지도에 요청하면 MAP_INVITATION400-7이고, 차단·대기 기록을 보기 전에 멈추며 저장·알림이 없다")
    void 꺼진_지도_요청은_MAP_INVITATION400_7_차단검사보다_먼저() {
        login(requester);
        Map hidden = Map.builder().id(MAP_ID).title("성수 맛집").description("설명").default_authority(MapAuthority.READ).build();
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(hidden));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation()));
        givenNotMember();

        assertCode(() -> mapService.requestMapShare(MAP_ID), ErrorStatus.MAP_JOIN_REQUEST_NOT_DISCOVERABLE);
        verify(userRepository, never()).isBlocking(anyLong(), anyLong());
        verify(mapInvitationRepository, never()).findByMapIdAndSenderIdAndReceiverId(anyLong(), anyLong(), anyLong());
        verify(mapInvitationRepository, never()).save(any());
        verifyNoInteractions(fcmService);
    }

    // ===== 수락·거절 =====

    @Test
    @DisplayName("소유자가 참여 요청을 수락하면 요청자에게 MAP_JOIN_ACCEPTED 알림, 반대쪽 대기 초대는 ACCEPTED로 닫힌다")
    void 참여요청_수락시_요청자에게_MAP_JOIN_ACCEPTED_알림_반대쪽_초대_닫힘() {
        login(owner);
        MapInvitation joinRequest = request(InvitationStatus.PENDING, LocalDateTime.now());
        MapInvitation oppositeInvitation = invitation(InvitationStatus.PENDING);
        given(userRepository.findById(owner.getId())).willReturn(Optional.of(owner));
        given(mapInvitationRepository.findByIdAndReceiverId(REQUEST_ID, owner.getId())).willReturn(Optional.of(joinRequest));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation()));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, owner.getId(), requester.getId()))
                .willReturn(Optional.of(oppositeInvitation));

        mapService.acceptInvitation(REQUEST_ID);

        assertThat(joinRequest.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(oppositeInvitation.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verify(fcmService).sendToUser(
                eq(NotificationType.MAP_JOIN_ACCEPTED),
                eq(requester),
                eq("지도주인"),
                eq("성수 맛집"),
                eq(REQUEST_ID),
                eq(FcmService.extraData(
                        "mapId", MAP_ID,
                        "mapName", "성수 맛집",
                        "ownerNickname", "지도주인")));
    }

    @Test
    @DisplayName("초대받은 사람이 초대를 수락하면 알림은 없고(지금 그대로), 반대쪽 대기 참여 요청은 ACCEPTED로 닫힌다")
    void 초대_수락은_알림_없음_반대쪽_요청_닫힘() {
        login(requester);
        MapInvitation inv = invitation(InvitationStatus.PENDING);
        MapInvitation oppositeRequest = request(InvitationStatus.PENDING, LocalDateTime.now());
        given(userRepository.findById(requester.getId())).willReturn(Optional.of(requester));
        given(mapInvitationRepository.findByIdAndReceiverId(INVITATION_ID, requester.getId())).willReturn(Optional.of(inv));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation()));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, requester.getId(), owner.getId()))
                .willReturn(Optional.of(oppositeRequest));

        mapService.acceptInvitation(INVITATION_ID);

        assertThat(inv.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(oppositeRequest.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("반대쪽 기록이 이미 거절(DECLINED)이면 수락해도 그대로 둔다")
    void 반대쪽_거절_기록은_그대로() {
        login(owner);
        MapInvitation joinRequest = request(InvitationStatus.PENDING, LocalDateTime.now());
        MapInvitation oppositeInvitation = invitation(InvitationStatus.DECLINED);
        given(userRepository.findById(owner.getId())).willReturn(Optional.of(owner));
        given(mapInvitationRepository.findByIdAndReceiverId(REQUEST_ID, owner.getId())).willReturn(Optional.of(joinRequest));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation()));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, owner.getId(), requester.getId()))
                .willReturn(Optional.of(oppositeInvitation));

        mapService.acceptInvitation(REQUEST_ID);

        assertThat(oppositeInvitation.getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }

    @Test
    @DisplayName("참여 요청 거절은 알림을 보내지 않고 반대쪽 기록도 건드리지 않는다")
    void 거절은_알림_없음() {
        login(owner);
        MapInvitation joinRequest = request(InvitationStatus.PENDING, LocalDateTime.now());
        given(mapInvitationRepository.findByIdAndReceiverId(REQUEST_ID, owner.getId())).willReturn(Optional.of(joinRequest));

        mapService.rejectInvitation(REQUEST_ID);

        assertThat(joinRequest.getStatus()).isEqualTo(InvitationStatus.DECLINED);
        verifyNoInteractions(fcmService);
        verify(mapInvitationRepository, never()).findByMapIdAndSenderIdAndReceiverId(anyLong(), anyLong(), anyLong());
    }

    // ===== 취소 =====

    @Test
    @DisplayName("요청자가 대기 중 요청을 취소하면 그 기록을 지우고 알림은 없다")
    void 요청자가_대기중_요청_취소하면_행_삭제() {
        login(requester);
        givenMapAndOwner();
        MapInvitation existing = request(InvitationStatus.PENDING, LocalDateTime.now());
        givenExisting(existing);

        mapService.cancelJoinRequest(MAP_ID);

        verify(mapInvitationRepository).delete(existing);
        verifyNoInteractions(fcmService);
    }

    @Test
    @DisplayName("내 요청 기록이 없으면(소유자·제3자 포함) 취소는 MAP_INVITATION400-1")
    void 요청_없으면_취소_MAP_INVITATION400_1() {
        login(requester);
        givenMapAndOwner();
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, requester.getId(), owner.getId())).willReturn(Optional.empty());

        assertCode(() -> mapService.cancelJoinRequest(MAP_ID), ErrorStatus.MAP_INVITATION_NOT_EXISTS);
        verify(mapInvitationRepository, never()).delete(any());
    }

    @Test
    @DisplayName("이미 처리된(수락·거절) 요청은 취소할 수 없다: MAP_INVITATION400-2")
    void 처리된_요청_취소는_MAP_INVITATION400_2() {
        login(requester);
        givenMapAndOwner();
        givenExisting(request(InvitationStatus.DECLINED, LocalDateTime.now()));

        assertCode(() -> mapService.cancelJoinRequest(MAP_ID), ErrorStatus.MAP_INVITATION_ALREADY_PROCESSED);
        verify(mapInvitationRepository, never()).delete(any());
    }

    @Test
    @DisplayName("없는 지도의 요청 취소는 MAP400-1")
    void 없는_지도_취소는_MAP400_1() {
        login(requester);
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.empty());

        assertCode(() -> mapService.cancelJoinRequest(MAP_ID), ErrorStatus.MAP_NOT_EXISTS);
    }

    // ===== helpers =====

    private void login(User user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(user.getId().toString(), null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    private void givenMapAndOwner() {
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation()));
    }

    private void givenNotMember() {
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
    }

    private void givenExisting(MapInvitation existing) {
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, requester.getId(), owner.getId()))
                .willReturn(Optional.of(existing));
    }

    private void verifyJoinRequestPush(Long eventId) {
        verify(fcmService).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST), eq(owner), anyString(), anyString(), eq(eventId), any());
    }

    private MapParticipation ownerParticipation() {
        return MapParticipation.builder().map(map).user(owner).authority(MapAuthority.ALL).role(MapRole.OWNER).build();
    }

    /** 참여 요청 기록: 보낸 사람=요청자, 받는 사람=소유자 */
    private MapInvitation request(InvitationStatus status, LocalDateTime updatedAt) {
        MapInvitation invitation = MapInvitation.builder()
                .id(REQUEST_ID).map(map).sender(requester).receiver(owner).status(status).build();
        ReflectionTestUtils.setField(invitation, "updatedAt", updatedAt);
        return invitation;
    }

    /** 초대 기록: 보낸 사람=소유자, 받는 사람=요청자 */
    private MapInvitation invitation(InvitationStatus status) {
        return MapInvitation.builder()
                .id(INVITATION_ID).map(map).sender(owner).receiver(requester).status(status).build();
    }

    private static User user(Long id, String nickname) {
        return User.builder().id(id).nickname(nickname).email(nickname + "@test.com").roleName(RoleType.ROLE_USER).build();
    }

    private static void assertCode(Runnable action, ErrorStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(GeneralException.class)
                .satisfies(e -> assertThat(((GeneralException) e).getErrorReason().getCode())
                        .isEqualTo(expected.getReason().getCode()));
    }
}
