package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.GeneralException;
import com.eatall.backend.apiPayload.exception.handler.MapInviteLinkExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.MapInviteLink;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapInviteLinkRepository;
import com.eatall.backend.repository.MapMemberBanRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * #201 링크로 지도 초대: 만들기·지금 링크·끄기(소유자), 정보 조회(로그인 없음), 링크 참여 규칙
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("지도 초대 링크 (#201)")
class 지도_초대_링크_테스트 {

    private static final Long MAP_ID = 100L;
    private static final String TOKEN = "q3Zc9yS1mVb0eXk2pR7tLwA4hN8uJ6dF5gHs-ZxY_Qo";
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 21, 0, 0);

    @InjectMocks
    private MapInviteLinkService service;

    @Mock
    private MapRepository mapRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private MapInvitationRepository mapInvitationRepository;
    @Mock
    private MapInviteLinkRepository mapInviteLinkRepository;
    @Mock
    private MapMemberBanRepository mapMemberBanRepository;
    @Mock
    private UserRepository userRepository;

    private final User owner = user(1L, "지도주인");
    private final User member = user(2L, "멤버");
    private final User guest = user(3L, "손님");
    private final Map map = Map.builder().id(MAP_ID).title("성수 맛집").description("회사 근처 점심")
            .default_authority(MapAuthority.READ).thumbnailUrl("/api/reviews/images/map_x.jpg").build();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "clock", Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    // ===== 만들기 =====

    @Test
    @DisplayName("소유자가 만들면 43자 URL 안전 토큰, 설정 주소+토큰의 inviteUrl, 7일 뒤 만료 시각을 주고 지도 행을 잠근다")
    void 소유자가_만들면_43자_토큰과_7일_뒤_만료() {
        login(owner);
        givenLockedMapAndRole(owner, MapRole.OWNER);
        given(mapInviteLinkRepository.findActiveByMapId(MAP_ID, NOW)).willReturn(List.of());
        given(mapInviteLinkRepository.existsByToken(anyString())).willReturn(false);
        given(mapInviteLinkRepository.save(any(MapInviteLink.class))).willAnswer(invocation -> invocation.getArgument(0));

        MapResponseDTO.InviteLink result = service.createInviteLink(MAP_ID);

        assertThat(result.getActive()).isTrue();
        assertThat(result.getToken()).matches("[A-Za-z0-9_-]{43}");
        assertThat(result.getToken()).doesNotContain(String.valueOf(MAP_ID));
        assertThat(result.getInviteUrl()).isEqualTo("https://mateatall.com/invite/" + result.getToken());
        assertThat(result.getExpiresAt()).isEqualTo(NOW.plusDays(7));

        ArgumentCaptor<MapInviteLink> saved = ArgumentCaptor.forClass(MapInviteLink.class);
        verify(mapInviteLinkRepository).save(saved.capture());
        assertThat(saved.getValue().getMap()).isSameAs(map);
        assertThat(saved.getValue().getCreatedBy()).isSameAs(owner);
        assertThat(saved.getValue().getDisabledAt()).isNull();
        verify(mapRepository).findByIdForUpdate(MAP_ID);
    }

    @Test
    @DisplayName("토큰은 부를 때마다 다른 무작위 값이다(1000번 중복 없음)")
    void 토큰은_무작위() {
        Set<String> tokens = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            tokens.add(service.newToken());
        }
        assertThat(tokens).hasSize(1000).allMatch(t -> t.matches("[A-Za-z0-9_-]{43}"));
    }

    @Test
    @DisplayName("쓸 수 있는 링크가 있으면 새로 만들지 않고 같은 토큰과 같은 만료 시각을 준다(기간 연장 없음)")
    void 활성_링크가_있으면_그대로_돌려준다() {
        login(owner);
        givenLockedMapAndRole(owner, MapRole.OWNER);
        MapInviteLink existing = link(NOW.plusDays(3), null);
        given(mapInviteLinkRepository.findActiveByMapId(MAP_ID, NOW)).willReturn(List.of(existing));

        MapResponseDTO.InviteLink result = service.createInviteLink(MAP_ID);

        assertThat(result.getToken()).isEqualTo(TOKEN);
        assertThat(result.getExpiresAt()).isEqualTo(NOW.plusDays(3));
        verify(mapInviteLinkRepository, never()).save(any());
    }

    @Test
    @DisplayName("유효 기간 설정 값을 바꾸면 만료 시각이 바뀐다 (map.invite-link.valid-days)")
    void 유효_기간_설정값() {
        ReflectionTestUtils.setField(service, "validDays", 3L);
        ReflectionTestUtils.setField(service, "baseUrl", "https://example.test/i/");
        login(owner);
        givenLockedMapAndRole(owner, MapRole.OWNER);
        given(mapInviteLinkRepository.findActiveByMapId(MAP_ID, NOW)).willReturn(List.of());
        given(mapInviteLinkRepository.existsByToken(anyString())).willReturn(false);
        given(mapInviteLinkRepository.save(any(MapInviteLink.class))).willAnswer(invocation -> invocation.getArgument(0));

        MapResponseDTO.InviteLink result = service.createInviteLink(MAP_ID);

        assertThat(result.getExpiresAt()).isEqualTo(NOW.plusDays(3));
        assertThat(result.getInviteUrl()).isEqualTo("https://example.test/i/" + result.getToken());
    }

    @Test
    @DisplayName("소유자가 아니면 만들기·조회·끄기 모두 MAP400-3, 링크를 만들거나 끄지 않는다")
    void 소유자가_아니면_MAP400_3() {
        login(member);
        givenLockedMapAndRole(member, MapRole.MEMBER);
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(map));

        assertCode(() -> service.createInviteLink(MAP_ID), ErrorStatus.MAP_NOT_OWNER);
        assertCode(() -> service.getActiveInviteLink(MAP_ID), ErrorStatus.MAP_NOT_OWNER);
        assertCode(() -> service.disableInviteLink(MAP_ID), ErrorStatus.MAP_NOT_OWNER);
        verify(mapInviteLinkRepository, never()).save(any());
        verify(mapInviteLinkRepository, never()).findActiveByMapId(anyLong(), any());
    }

    @Test
    @DisplayName("참여하지 않은 사람은 MAP_PARTICIPANT400-1, 없는 지도는 MAP400-1")
    void 비참여자_MAP_PARTICIPANT400_1_없는_지도_MAP400_1() {
        login(guest);
        given(mapRepository.findByIdForUpdate(MAP_ID)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, guest.getId())).willReturn(Optional.empty());
        assertCode(() -> service.createInviteLink(MAP_ID), ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS);

        given(mapRepository.findById(999L)).willReturn(Optional.empty());
        assertCode(() -> service.getActiveInviteLink(999L), ErrorStatus.MAP_NOT_EXISTS);
    }

    // ===== 지금 링크·끄기 =====

    @Test
    @DisplayName("쓸 수 있는 링크가 없으면 지금 링크 조회는 오류 없이 active=false, 나머지 null")
    void 지금_링크_없으면_active_false() {
        login(owner);
        givenMapAndRole(owner, MapRole.OWNER);
        given(mapInviteLinkRepository.findActiveByMapId(MAP_ID, NOW)).willReturn(List.of());

        MapResponseDTO.InviteLink result = service.getActiveInviteLink(MAP_ID);

        assertThat(result.getActive()).isFalse();
        assertThat(result.getToken()).isNull();
        assertThat(result.getInviteUrl()).isNull();
        assertThat(result.getExpiresAt()).isNull();
    }

    @Test
    @DisplayName("끄면 쓸 수 있는 링크의 disabledAt이 지금 시각이 되고 응답은 active=false. 링크가 없어도 성공")
    void 끄기() {
        login(owner);
        givenMapAndRole(owner, MapRole.OWNER);
        MapInviteLink active = link(NOW.plusDays(7), null);
        given(mapInviteLinkRepository.findActiveByMapId(MAP_ID, NOW)).willReturn(List.of(active), List.of());

        assertThat(service.disableInviteLink(MAP_ID).getActive()).isFalse();
        assertThat(active.getDisabledAt()).isEqualTo(NOW);

        assertThat(service.disableInviteLink(MAP_ID).getActive()).isFalse();
    }

    // ===== 링크 상태 (정보 조회·참여 공통) =====

    @Test
    @DisplayName("꺼진 링크는 정보 조회·참여 모두 MAP_INVITE_LINK400-3이고 result가 없다")
    void 끈_링크_400_3() {
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(link(NOW.plusDays(7), NOW.minusHours(1))));
        assertLinkCode(() -> service.getInviteLinkInfo(TOKEN), ErrorStatus.MAP_INVITE_LINK_DISABLED);

        login(guest);
        given(userRepository.findById(guest.getId())).willReturn(Optional.of(guest));
        assertLinkCode(() -> service.joinByInviteLink(TOKEN), ErrorStatus.MAP_INVITE_LINK_DISABLED);
        verify(mapParticipationRepository, never()).save(any());
    }

    @Test
    @DisplayName("만료된 링크(만료 시각 = 지금 포함)는 정보 조회·참여 모두 MAP_INVITE_LINK400-2")
    void 만료_링크_400_2() {
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(link(NOW, null)));
        assertLinkCode(() -> service.getInviteLinkInfo(TOKEN), ErrorStatus.MAP_INVITE_LINK_EXPIRED);

        login(guest);
        given(userRepository.findById(guest.getId())).willReturn(Optional.of(guest));
        assertLinkCode(() -> service.joinByInviteLink(TOKEN), ErrorStatus.MAP_INVITE_LINK_EXPIRED);
        verify(mapParticipationRepository, never()).save(any());
    }

    @Test
    @DisplayName("꺼졌고 만료도 된 링크는 꺼짐(400-3)으로 답한다")
    void 꺼짐과_만료가_겹치면_꺼짐() {
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(link(NOW.minusDays(1), NOW.minusDays(2))));
        assertLinkCode(() -> service.getInviteLinkInfo(TOKEN), ErrorStatus.MAP_INVITE_LINK_DISABLED);
    }

    @Test
    @DisplayName("없는 토큰은 MAP_INVITE_LINK400-1")
    void 없는_토큰_400_1() {
        given(mapInviteLinkRepository.findByToken("nope")).willReturn(Optional.empty());
        assertLinkCode(() -> service.getInviteLinkInfo("nope"), ErrorStatus.MAP_INVITE_LINK_NOT_EXISTS);
    }

    // ===== 정보 조회 =====

    @Test
    @DisplayName("로그인 없이 정보 조회: 지도 이름·설명, 소유자 닉네임·프로필, 마커 수, 멤버 수, 만료 시각")
    void 로그인_없이_정보_조회() {
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(link(NOW.plusDays(7), null)));
        given(mapParticipationRepository.countMapStatsByMapIds(List.of(MAP_ID))).willReturn(List.of(stats(12L, 3L)));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(participation(owner, MapRole.OWNER)));

        MapResponseDTO.InviteLinkInfo info = service.getInviteLinkInfo(TOKEN);

        assertThat(info.getMapTitle()).isEqualTo("성수 맛집");
        assertThat(info.getMapDescription()).isEqualTo("회사 근처 점심");
        assertThat(info.getOwnerNickname()).isEqualTo("지도주인");
        assertThat(info.getOwnerProfileImage().getCustomImageType()).isEqualTo(ImageType.CAT);
        assertThat(info.getMarkerCount()).isEqualTo(12L);
        assertThat(info.getParticipantCount()).isEqualTo(3L);
        assertThat(info.getExpiresAt()).isEqualTo(NOW.plusDays(7));
        verify(userRepository, never()).findById(anyLong());
    }

    // ===== 참여 =====

    @Test
    @DisplayName("링크로 참여하면 지도 기본 권한(READ)의 MEMBER가 되고 mapId·authority를 준다")
    void 링크로_참여하면_기본_권한_MEMBER_READ() {
        assertJoinWithDefaultAuthority(MapAuthority.READ);
    }

    @Test
    @DisplayName("지도 기본 권한이 EDIT이면 EDIT으로 참여한다")
    void 링크로_참여하면_기본_권한_MEMBER_EDIT() {
        assertJoinWithDefaultAuthority(MapAuthority.EDIT);
    }

    @Test
    @DisplayName("이미 멤버면 MAP_PARTICIPANT400-2와 result.mapId, 참여 행을 만들지 않는다")
    void 이미_멤버면_400_2와_mapId() {
        givenJoinable(guest);
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, guest.getId())).willReturn(true);

        assertThatThrownBy(() -> service.joinByInviteLink(TOKEN))
                .isInstanceOf(MapInviteLinkExceptionHandler.class)
                .satisfies(e -> {
                    MapInviteLinkExceptionHandler ex = (MapInviteLinkExceptionHandler) e;
                    assertThat(ex.getErrorReason().getCode()).isEqualTo("MAP_PARTICIPANT400-2");
                    assertThat(((MapResponseDTO.InviteLinkAlreadyMember) ex.getResult()).getMapId()).isEqualTo(MAP_ID);
                });
        verify(mapParticipationRepository, never()).save(any());
    }

    @Test
    @DisplayName("강퇴 기록이 있으면 MAP_INVITE_LINK400-4, 참여 행을 만들지 않는다")
    void 강퇴된_사람은_400_4() {
        givenJoinable(guest);
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, guest.getId())).willReturn(false);
        given(mapMemberBanRepository.existsByMapIdAndUserId(MAP_ID, guest.getId())).willReturn(true);

        assertLinkCode(() -> service.joinByInviteLink(TOKEN), ErrorStatus.MAP_INVITE_LINK_BANNED);
        verify(mapParticipationRepository, never()).save(any());
    }

    @Test
    @DisplayName("링크로 참여하면 그 사람과 소유자 사이의 대기 중 초대·참여 요청이 ACCEPTED로 닫힌다")
    void 참여하면_대기_기록_닫힘() {
        givenJoinable(guest);
        givenNotMemberNotBanned(guest);
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(participation(owner, MapRole.OWNER)));
        MapInvitation invitation = MapInvitation.builder().id(31L).map(map).sender(owner).receiver(guest).status(InvitationStatus.PENDING).build();
        MapInvitation request = MapInvitation.builder().id(32L).map(map).sender(guest).receiver(owner).status(InvitationStatus.PENDING).build();
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, owner.getId(), guest.getId())).willReturn(Optional.of(invitation));
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, guest.getId(), owner.getId())).willReturn(Optional.of(request));

        service.joinByInviteLink(TOKEN);

        assertThat(invitation.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(request.getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
    }

    @Test
    @DisplayName("거절된 기록은 링크 참여 때 그대로 둔다")
    void 거절된_기록은_그대로() {
        givenJoinable(guest);
        givenNotMemberNotBanned(guest);
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(participation(owner, MapRole.OWNER)));
        MapInvitation declined = MapInvitation.builder().id(31L).map(map).sender(owner).receiver(guest).status(InvitationStatus.DECLINED).build();
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, owner.getId(), guest.getId())).willReturn(Optional.of(declined));
        given(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(MAP_ID, guest.getId(), owner.getId())).willReturn(Optional.empty());

        service.joinByInviteLink(TOKEN);

        assertThat(declined.getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }

    @Test
    @DisplayName("비로그인 참여는 USER400-4, 링크를 읽지 않는다")
    void 비로그인_참여_USER400_4() {
        assertCode(() -> service.joinByInviteLink(TOKEN), ErrorStatus.USER_NOT_AUTHORIZED);
        verify(mapInviteLinkRepository, never()).findByToken(anyString());
    }

    // ---- helpers ----

    private void assertJoinWithDefaultAuthority(MapAuthority defaultAuthority) {
        Map target = Map.builder().id(MAP_ID).title("성수 맛집").description("설명").default_authority(defaultAuthority).build();
        login(guest);
        given(userRepository.findById(guest.getId())).willReturn(Optional.of(guest));
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(linkOf(target, NOW.plusDays(7), null)));
        given(mapRepository.findByIdForUpdate(MAP_ID)).willReturn(Optional.of(target));
        givenNotMemberNotBanned(guest);
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.empty());

        MapResponseDTO.InviteLinkJoin result = service.joinByInviteLink(TOKEN);

        assertThat(result.getMapId()).isEqualTo(MAP_ID);
        assertThat(result.getAuthority()).isEqualTo(defaultAuthority);
        ArgumentCaptor<MapParticipation> saved = ArgumentCaptor.forClass(MapParticipation.class);
        verify(mapParticipationRepository).save(saved.capture());
        assertThat(saved.getValue().getRole()).isEqualTo(MapRole.MEMBER);
        assertThat(saved.getValue().getAuthority()).isEqualTo(defaultAuthority);
        assertThat(saved.getValue().getUser()).isSameAs(guest);
        assertThat(saved.getValue().getMap()).isSameAs(target);
    }

    private void givenJoinable(User user) {
        login(user);
        given(userRepository.findById(user.getId())).willReturn(Optional.of(user));
        given(mapInviteLinkRepository.findByToken(TOKEN)).willReturn(Optional.of(link(NOW.plusDays(7), null)));
        given(mapRepository.findByIdForUpdate(MAP_ID)).willReturn(Optional.of(map));
    }

    private void givenNotMemberNotBanned(User user) {
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, user.getId())).willReturn(false);
        given(mapMemberBanRepository.existsByMapIdAndUserId(MAP_ID, user.getId())).willReturn(false);
    }

    private void givenLockedMapAndRole(User user, MapRole role) {
        given(mapRepository.findByIdForUpdate(MAP_ID)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, user.getId())).willReturn(Optional.of(participation(user, role)));
    }

    private void givenMapAndRole(User user, MapRole role) {
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, user.getId())).willReturn(Optional.of(participation(user, role)));
    }

    private MapParticipation participation(User user, MapRole role) {
        return MapParticipation.builder().map(map).user(user).role(role)
                .authority(role == MapRole.OWNER ? MapAuthority.ALL : MapAuthority.READ).build();
    }

    private MapInviteLink link(LocalDateTime expiresAt, LocalDateTime disabledAt) {
        return linkOf(map, expiresAt, disabledAt);
    }

    private MapInviteLink linkOf(Map target, LocalDateTime expiresAt, LocalDateTime disabledAt) {
        return MapInviteLink.builder().id(7L).map(target).createdBy(owner).token(TOKEN)
                .expiresAt(expiresAt).disabledAt(disabledAt).build();
    }

    private static MapParticipationRepository.MapStats stats(long markers, long participants) {
        return new MapParticipationRepository.MapStats() {
            public Long getMapId() { return MAP_ID; }
            public Long getMarkerCount() { return markers; }
            public Long getParticipantCount() { return participants; }
        };
    }

    private void login(User user) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(user.getId().toString(), null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    private static User user(Long id, String nickname) {
        return User.builder().id(id).nickname(nickname).email(nickname + "@test.com")
                .roleName(RoleType.ROLE_USER).customImageType(ImageType.CAT).build();
    }

    private static void assertCode(Runnable action, ErrorStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(GeneralException.class)
                .satisfies(e -> assertThat(((GeneralException) e).getErrorReason().getCode())
                        .isEqualTo(expected.getReason().getCode()));
    }

    private static void assertLinkCode(Runnable action, ErrorStatus expected) {
        assertThatThrownBy(action::run)
                .isInstanceOf(MapInviteLinkExceptionHandler.class)
                .satisfies(e -> {
                    MapInviteLinkExceptionHandler ex = (MapInviteLinkExceptionHandler) e;
                    assertThat(ex.getErrorReason().getCode()).isEqualTo(expected.getReason().getCode());
                    assertThat(ex.getResult()).isNull();
                });
    }
}
