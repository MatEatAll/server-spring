package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.MapInvitationExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.constant.UserConstant;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Assertions;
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

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 지도_테스트 {

    private static final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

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

    // #198: 참여 요청 수락 시 요청자 알림을 보내므로 목으로 둔다
    @Mock
    private FcmService fcmService;

    private User normalUser;

    @BeforeEach
    void setUp() {
        // 테스트용 일반 유저 계정 생성
        normalUser = User.builder()
                .id(1L)
                .nickname("userTest")
                .email("user@test.com")
                .roleName(RoleType.ROLE_USER)
                .build();
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        UsernamePasswordAuthenticationToken auth =
                new UsernamePasswordAuthenticationToken(userId.toString(), null, Collections.emptyList());
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
    }

    @DisplayName("지도 생성")
    @Test
    void 지도_생성_테스트() {
        // given
        Long userId = 1L;
        setAuthenticatedUserId(userId);

        MapRequestDTO.Create requestDto = MapRequestDTO.Create.builder()
                .title("지도 제목")
                .description("테스트용 지도를 생성했습니다.")
                .groupCategory(GroupCategory.FAMILY)
                .placeCategory(PlaceCategory.SCHOOL)
                .defaultAuthority(MapAuthority.ALL)
                .build();
        
        // Mocking: AuthenticationUtil.getAuthenticatedUserId() 로 유저를 찾을 때 반환
        given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));

        // when
        MapResponseDTO.Create responseDto = mapService.createMap(requestDto);

        // then
        Assertions.assertEquals("지도 제목", responseDto.getTitle());
        verify(mapRepository, times(1)).save(any(Map.class));
    }

    @DisplayName("지도 생성 요청은 카테고리를 비워도 검증에 성공한다")
    @Test
    void 지도_생성_카테고리_미선택_허용_테스트() {
        MapRequestDTO.Create requestDto = MapRequestDTO.Create.builder()
                .title("지도 제목")
                .description("테스트용 지도를 생성했습니다.")
                .groupCategory(null)
                .placeCategory(null)
                .defaultAuthority(MapAuthority.READ)
                .build();

        Set<ConstraintViolation<MapRequestDTO.Create>> violations = validator.validate(requestDto);

        Assertions.assertTrue(violations.isEmpty());
    }

    @DisplayName("지도 생성 요청에서 기본 멤버 권한은 필수다")
    @Test
    void 지도_생성_기본권한_필수_검증_테스트() {
        MapRequestDTO.Create requestDto = MapRequestDTO.Create.builder()
                .title("지도 제목")
                .description("테스트용 지도를 생성했습니다.")
                .groupCategory(null)
                .placeCategory(null)
                .defaultAuthority(null)
                .build();

        Set<ConstraintViolation<MapRequestDTO.Create>> violations = validator.validate(requestDto);

        Assertions.assertFalse(violations.isEmpty());
        Assertions.assertTrue(violations.stream()
                .anyMatch(v -> "defaultAuthority".equals(v.getPropertyPath().toString())));
    }

    @DisplayName("존재하지 않는 지도를 조회할 때 예외 발생 테스트 (MAP_NOT_EXISTS)")
    @Test
    void 존재하지_않는_지도_조회_예외_테스트() {
        // given
        Long userId = 1L;
        setAuthenticatedUserId(userId);
        Long notExistingMapId = 99999L;

        // Mocking: 해당 지도를 찾지 못함
        given(mapRepository.findById(notExistingMapId)).willReturn(Optional.empty());

        // when & then
        MapExceptionHandler exception = Assertions.assertThrows(MapExceptionHandler.class, () -> {
            mapService.searchMembers(notExistingMapId);
        });

        Assertions.assertEquals(ErrorStatus.MAP_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(mapRepository, times(1)).findById(notExistingMapId);
    }

    @DisplayName("지도 소유자가 아닌 사용자가 지도를 삭제할 때 예외 발생 테스트 (MAP_NOT_OWNER)")
    @Test
    void 지도_삭제_소유자아님_예외_테스트() {
        // given
        Long userId = 1L;
        setAuthenticatedUserId(userId);
        Long mapId = 100L;

        Map map = Map.builder().title("오너의 지도").build();

        // normalUser는 MEMBER로 참여 중이므로 삭제 권한 없음
        MapParticipation participation = MapParticipation.builder()
                .map(map)
                .user(normalUser)
                .authority(MapAuthority.ALL)
                .role(MapRole.MEMBER) // OWNER가 아님
                .build();

        // Mocking: 지도를 가져올 때 권한이 MEMBER인 Participation 반환
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, userId)).willReturn(Optional.of(participation));

        // when & then
        MapParticipationExceptionHandler exception = Assertions.assertThrows(MapParticipationExceptionHandler.class, () -> {
            mapService.deleteMap(mapId);
        });

        Assertions.assertEquals(ErrorStatus.MAP_NOT_OWNER.getReason().getCode(), exception.getErrorReason().getCode());
    }

    @DisplayName("권한 없는 지도의 제목 수정 시 예외 발생 테스트 (MAP_FORBIDDEN_AUTHORITY)")
    @Test
    void 지도_제목_수정_권한없음_예외_테스트() {
        // given
        Long userId = 1L;
        setAuthenticatedUserId(userId);
        Long mapId = 100L;

        Map map = Map.builder().title("다른 사용자의 지도").build();

        MapParticipation participation = MapParticipation.builder()
                .map(map)
                .user(normalUser)
                .authority(MapAuthority.READ) // READ 권한
                .role(MapRole.MEMBER)
                .build();

        MapRequestDTO.UpdateTitle requestDto = MapRequestDTO.UpdateTitle.builder()
                .title("수정 시도")
                .build();

        // getAuthenticatedUser Mocking
        given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
        // Mocking: 지도를 가져올 때 권한이 READ인 Participation 반환
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, userId)).willReturn(Optional.of(participation));

        // when & then
        MapExceptionHandler exception = Assertions.assertThrows(MapExceptionHandler.class, () -> {
            mapService.updateTitle(requestDto, mapId);
        });

        Assertions.assertEquals(ErrorStatus.MAP_FORBIDDEN_AUTHORITY.getReason().getCode(), exception.getErrorReason().getCode());
    }

    // ===== #154 멤버 강퇴·권한 변경은 지도 관리자만 =====

    private MapParticipation participationOf(User user, MapRole role) {
        return MapParticipation.builder()
                .map(Map.builder().title("지도").build())
                .user(user)
                .authority(MapAuthority.ALL)
                .role(role)
                .build();
    }

    @DisplayName("관리자가 아닌 참여자가 멤버를 강퇴하면 MAP_NOT_OWNER로 거절하고 아무도 삭제하지 않는다")
    @Test
    void 멤버_강퇴_관리자아님_예외_테스트() {
        Long requesterId = 1L;
        Long mapId = 100L;
        setAuthenticatedUserId(requesterId);

        given(mapRepository.findById(mapId)).willReturn(Optional.of(Map.builder().title("지도").build()));
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, requesterId))
                .willReturn(Optional.of(participationOf(normalUser, MapRole.MEMBER)));

        MapRequestDTO.RemoveMembers requestDto = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L)).build();

        MapExceptionHandler exception = Assertions.assertThrows(MapExceptionHandler.class,
                () -> mapService.removeMembers(mapId, requestDto));

        Assertions.assertEquals(ErrorStatus.MAP_NOT_OWNER.getReason().getCode(), exception.getErrorReason().getCode());
        verify(mapParticipationRepository, never()).delete(any());
    }

    @DisplayName("지도에 참여하지 않은 사용자가 멤버를 강퇴하면 MAP_PARTICIPANT_NOT_EXISTS로 거절한다")
    @Test
    void 멤버_강퇴_비참여자_예외_테스트() {
        Long requesterId = 1L;
        Long mapId = 100L;
        setAuthenticatedUserId(requesterId);

        given(mapRepository.findById(mapId)).willReturn(Optional.of(Map.builder().title("지도").build()));
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, requesterId)).willReturn(Optional.empty());

        MapRequestDTO.RemoveMembers requestDto = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L)).build();

        MapParticipationExceptionHandler exception = Assertions.assertThrows(MapParticipationExceptionHandler.class,
                () -> mapService.removeMembers(mapId, requestDto));

        Assertions.assertEquals(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(mapParticipationRepository, never()).delete(any());
    }

    @DisplayName("존재하지 않는 지도에서 멤버를 강퇴하면 MAP_NOT_EXISTS로 거절한다")
    @Test
    void 멤버_강퇴_지도없음_예외_테스트() {
        Long mapId = 99999L;
        setAuthenticatedUserId(1L);

        given(mapRepository.findById(mapId)).willReturn(Optional.empty());

        MapRequestDTO.RemoveMembers requestDto = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L)).build();

        MapExceptionHandler exception = Assertions.assertThrows(MapExceptionHandler.class,
                () -> mapService.removeMembers(mapId, requestDto));

        Assertions.assertEquals(ErrorStatus.MAP_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
    }

    @DisplayName("지도 관리자는 멤버를 강퇴할 수 있다")
    @Test
    void 멤버_강퇴_관리자_성공_테스트() {
        Long ownerId = 1L;
        Long memberId = 2L;
        Long mapId = 100L;
        setAuthenticatedUserId(ownerId);

        User member = User.builder().id(memberId).nickname("member").email("member@test.com").roleName(RoleType.ROLE_USER).build();
        MapParticipation memberParticipation = participationOf(member, MapRole.MEMBER);

        given(mapRepository.findById(mapId)).willReturn(Optional.of(Map.builder().title("지도").build()));
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, ownerId))
                .willReturn(Optional.of(participationOf(normalUser, MapRole.OWNER)));
        given(userRepository.existsById(memberId)).willReturn(true);
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, memberId)).willReturn(Optional.of(memberParticipation));
        given(mapParticipationRepository.findAllByMapId(mapId)).willReturn(List.of());

        mapService.removeMembers(mapId, MapRequestDTO.RemoveMembers.builder().userIds(List.of(memberId)).build());

        verify(mapParticipationRepository, times(1)).delete(memberParticipation);
    }

    @DisplayName("관리자가 아닌 참여자가 멤버 권한을 바꾸면 MAP_NOT_OWNER로 거절한다")
    @Test
    void 멤버_권한변경_관리자아님_예외_테스트() {
        Long requesterId = 1L;
        Long mapId = 100L;
        setAuthenticatedUserId(requesterId);

        given(mapRepository.findById(mapId)).willReturn(Optional.of(Map.builder().title("지도").build()));
        given(mapParticipationRepository.findByMapIdAndUserId(mapId, requesterId))
                .willReturn(Optional.of(participationOf(normalUser, MapRole.MEMBER)));

        MapRequestDTO.UpdateAuthority requestDto = MapRequestDTO.UpdateAuthority.builder()
                .userIds(List.of(2L)).mapAuthority(MapAuthority.READ).build();

        MapExceptionHandler exception = Assertions.assertThrows(MapExceptionHandler.class,
                () -> mapService.updateMembersAuthority(mapId, requestDto));

        Assertions.assertEquals(ErrorStatus.MAP_NOT_OWNER.getReason().getCode(), exception.getErrorReason().getCode());
    }

    private MapParticipation participationOf(Map map, User user, MapRole role, MapAuthority authority) {
        return MapParticipation.builder()
                .map(map)
                .user(user)
                .authority(authority)
                .role(role)
                .build();
    }

    private Map mapOf(Long mapId, String title) {
        Map map = Map.builder().id(mapId).title(title).build();
        // 지도 목록 응답은 생성일(yyyy.MM.dd)을 포맷하므로 감사 필드를 직접 채운다
        ReflectionTestUtils.setField(map, "createdAt", LocalDateTime.of(2026, 12, 1, 10, 0));
        return map;
    }

    @DisplayName("멤버 목록 조회 응답의 각 멤버에 authority가 담기고, 값이 없는 행은 null 그대로 둔다 (#137)")
    @Test
    void 멤버_목록_조회_권한_포함_테스트() {
        Long mapId = 100L;
        setAuthenticatedUserId(normalUser.getId());

        Map map = mapOf(mapId, "지도");
        User editor = User.builder().id(2L).nickname("editor").email("editor@test.com").roleName(RoleType.ROLE_USER).build();
        User reader = User.builder().id(3L).nickname("reader").email("reader@test.com").roleName(RoleType.ROLE_USER).build();
        User noAuthority = User.builder().id(4L).nickname("none").email("none@test.com").roleName(RoleType.ROLE_USER).build();

        given(mapRepository.findById(mapId)).willReturn(Optional.of(map));
        given(mapParticipationRepository.existsByMapIdAndUserId(mapId, normalUser.getId())).willReturn(true);
        given(mapParticipationRepository.findAllByMapId(mapId)).willReturn(List.of(
                participationOf(map, normalUser, MapRole.OWNER, MapAuthority.ALL),
                participationOf(map, editor, MapRole.MEMBER, MapAuthority.EDIT),
                participationOf(map, reader, MapRole.MEMBER, MapAuthority.READ),
                participationOf(map, noAuthority, MapRole.MEMBER, null)
        ));

        MapResponseDTO.SearchMembers response = mapService.searchMembers(mapId);

        Assertions.assertEquals(mapId, response.getMapId());
        Assertions.assertEquals(4, response.getMembers().size());
        Assertions.assertEquals(MapAuthority.ALL, response.getMembers().get(0).getAuthority());
        Assertions.assertEquals(MapAuthority.EDIT, response.getMembers().get(1).getAuthority());
        Assertions.assertEquals(MapAuthority.READ, response.getMembers().get(2).getAuthority());
        Assertions.assertNull(response.getMembers().get(3).getAuthority());
        // 기존 필드 유지
        Assertions.assertEquals(2L, response.getMembers().get(1).getUserId());
        Assertions.assertEquals("editor", response.getMembers().get(1).getNickname());
        Assertions.assertNotNull(response.getMembers().get(1).getProfileImage());
    }

    @DisplayName("지도 목록 조회 응답의 각 지도에 로그인한 사용자의 권한(myAuthority)이 담기고, 지도마다 추가 조회를 하지 않는다 (#137)")
    @Test
    void 지도_목록_조회_내권한_포함_테스트() {
        Long userId = normalUser.getId();
        setAuthenticatedUserId(userId);

        Map ownedMap = mapOf(10L, "내 지도");
        Map joinedMap = mapOf(20L, "참여 지도");

        given(mapParticipationRepository.findAllWithMapByUserId(userId)).willReturn(List.of(
                participationOf(ownedMap, normalUser, MapRole.OWNER, MapAuthority.ALL),
                participationOf(joinedMap, normalUser, MapRole.MEMBER, MapAuthority.READ)
        ));
        given(mapParticipationRepository.countMapStatsByMapIds(List.of(10L, 20L))).willReturn(List.of());

        MapResponseDTO.SearchMaps response = mapService.searchMapList();

        Assertions.assertEquals(2, response.getMaps().size());
        MapResponseDTO.SearchMap owned = response.getMaps().get(0);
        MapResponseDTO.SearchMap joined = response.getMaps().get(1);
        Assertions.assertEquals(MapAuthority.ALL, owned.getMyAuthority());
        Assertions.assertEquals(MapAuthority.READ, joined.getMyAuthority());
        // 기존 필드 유지
        Assertions.assertEquals(10L, owned.getMapId());
        Assertions.assertTrue(owned.isHost());
        Assertions.assertFalse(joined.isHost());
        Assertions.assertEquals("2026.12.01", joined.getCreatedAt());

        // 참여 행 목록 1회 + 집계 1회만. 지도별 참여 행 재조회 없음
        verify(mapParticipationRepository, times(1)).findAllWithMapByUserId(userId);
        verify(mapParticipationRepository, times(1)).countMapStatsByMapIds(any());
        verify(mapParticipationRepository, never()).findByMapIdAndUserId(anyLong(), anyLong());
        verify(mapParticipationRepository, never()).findAllByMapId(anyLong());
    }

    @DisplayName("지도 목록의 nickname·profileImage는 지도 소유자 값이고(내 지도는 내 값), 소유자는 지도 수와 관계없이 한 번에 조회한다 (#182)")
    @Test
    void 지도_목록_조회_소유자_정보_테스트() {
        Long userId = normalUser.getId();
        setAuthenticatedUserId(userId);

        User ownerA = User.builder().id(7L).nickname("ownerA").email("a@test.com").roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.FOX).build();
        User ownerB = User.builder().id(8L).nickname("ownerB").email("b@test.com").roleName(RoleType.ROLE_USER)
                .profileImage("https://example.com/b.png").build();

        Map ownedMap = mapOf(10L, "내 지도");
        Map joinedA = mapOf(20L, "A 지도");
        Map joinedB = mapOf(30L, "B 지도");
        Map orphan = mapOf(40L, "주인 없는 지도");

        given(mapParticipationRepository.findAllWithMapByUserId(userId)).willReturn(List.of(
                participationOf(ownedMap, normalUser, MapRole.OWNER, MapAuthority.ALL),
                participationOf(joinedA, normalUser, MapRole.MEMBER, MapAuthority.READ),
                participationOf(joinedB, normalUser, MapRole.MEMBER, MapAuthority.EDIT),
                participationOf(orphan, normalUser, MapRole.MEMBER, MapAuthority.READ)
        ));
        given(mapParticipationRepository.countMapStatsByMapIds(List.of(10L, 20L, 30L, 40L))).willReturn(List.of());
        given(mapParticipationRepository.findAllWithUserByMapIdInAndRole(List.of(10L, 20L, 30L, 40L), MapRole.OWNER))
                .willReturn(List.of(
                        participationOf(ownedMap, normalUser, MapRole.OWNER, MapAuthority.ALL),
                        participationOf(joinedA, ownerA, MapRole.OWNER, MapAuthority.ALL),
                        participationOf(joinedB, ownerB, MapRole.OWNER, MapAuthority.ALL)
                ));

        MapResponseDTO.SearchMaps response = mapService.searchMapList();

        Assertions.assertEquals(4, response.getMaps().size());
        MapResponseDTO.SearchMap owned = response.getMaps().get(0);
        MapResponseDTO.SearchMap a = response.getMaps().get(1);
        MapResponseDTO.SearchMap b = response.getMaps().get(2);
        MapResponseDTO.SearchMap o = response.getMaps().get(3);

        // 내 지도: 내 값 (기존과 같음)
        Assertions.assertTrue(owned.isHost());
        Assertions.assertEquals("userTest", owned.getNickname());
        // 참여 지도: 소유자 값, 프로필 변환은 기존 규칙(UserConverter.toProfileImageInfo)
        Assertions.assertFalse(a.isHost());
        Assertions.assertEquals("ownerA", a.getNickname());
        Assertions.assertEquals(ProfileImageType.CUSTOM, a.getProfileImage().getImageSource());
        Assertions.assertEquals(ImageType.FOX, a.getProfileImage().getCustomImageType());
        Assertions.assertEquals(MapAuthority.READ, a.getMyAuthority());
        Assertions.assertEquals("ownerB", b.getNickname());
        Assertions.assertEquals(ProfileImageType.UPLOADED, b.getProfileImage().getImageSource());
        Assertions.assertEquals("https://example.com/b.png", b.getProfileImage().getProfileImageUrl());
        Assertions.assertEquals(MapAuthority.EDIT, b.getMyAuthority());
        // 소유자 행 없음: 목록은 그대로, 탈퇴 회원 표시
        Assertions.assertEquals(UserConstant.WITHDRAWN_USER_NICKNAME, o.getNickname());
        Assertions.assertNull(o.getProfileImage());

        // 소유자 조회 1회. 지도별 소유자 조회 없음 (N+1 금지)
        verify(mapParticipationRepository, times(1)).findAllWithUserByMapIdInAndRole(any(), any());
        verify(mapParticipationRepository, never()).findByMapIdAndRole(anyLong(), any());
        verify(mapParticipationRepository, never()).findAllByMapId(anyLong());
    }

    @DisplayName("멤버 목록·지도 목록 응답 JSON에 authority·myAuthority가 enum 이름 문자열로 나가고 기존 필드는 그대로다 (#137)")
    @Test
    void 멤버_권한_응답_JSON_필드_테스트() throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();

        MapResponseDTO.SearchMembers members = MapResponseDTO.SearchMembers.builder()
                .mapId(100L)
                .members(List.of(
                        MapResponseDTO.SearchMember.builder().userId(2L).nickname("reader").authority(MapAuthority.READ).build(),
                        MapResponseDTO.SearchMember.builder().userId(3L).nickname("none").build()
                ))
                .build();
        JsonNode memberJson = objectMapper.readTree(objectMapper.writeValueAsString(members));
        JsonNode reader = memberJson.get("members").get(0);
        Assertions.assertEquals("READ", reader.get("authority").asText());
        Assertions.assertTrue(reader.has("userId"));
        Assertions.assertTrue(reader.has("nickname"));
        Assertions.assertTrue(reader.has("profileImage"));
        Assertions.assertTrue(memberJson.get("members").get(1).get("authority").isNull());

        MapResponseDTO.SearchMap map = MapResponseDTO.SearchMap.builder()
                .mapId(10L).title("지도").host(true).myAuthority(MapAuthority.EDIT).createdAt("2026.12.01").build();
        JsonNode mapJson = objectMapper.readTree(objectMapper.writeValueAsString(map));
        Assertions.assertEquals("EDIT", mapJson.get("myAuthority").asText());
        for (String field : List.of("mapId", "title", "description", "nickname", "profileImage", "markerCount",
                "participantCount", "groupCategory", "placeCategory", "host", "createdAt")) {
            Assertions.assertTrue(mapJson.has(field), "기존 필드 누락: " + field);
        }
    }

    // ===== #166 참여 요청·초대 수락 =====

    private static final Long INVITATION_ID = 10L;
    private static final Long MAP_ID = 100L;

    private User userOf(Long id, String nickname) {
        return User.builder().id(id).nickname(nickname).email(nickname + "@test.com").roleName(RoleType.ROLE_USER).build();
    }

    private Map mapWithDefaultAuthority(MapAuthority defaultAuthority) {
        return Map.builder().id(MAP_ID).title("지도").description("설명").default_authority(defaultAuthority).build();
    }

    private MapInvitation pendingInvitation(Map map, User sender, User receiver) {
        return MapInvitation.builder()
                .id(INVITATION_ID)
                .map(map)
                .sender(sender)
                .receiver(receiver)
                .status(InvitationStatus.PENDING)
                .build();
    }

    private MapParticipation ownerParticipation(Map map, User owner) {
        return MapParticipation.builder().map(map).user(owner).authority(MapAuthority.ALL).role(MapRole.OWNER).build();
    }

    @DisplayName("소유자가 참여 요청을 수락하면 요청을 보낸 사용자가 지도 기본 권한의 MEMBER로 추가된다")
    @Test
    void 참여요청_소유자_수락_요청자_참여_테스트() {
        User owner = userOf(1L, "owner");
        User requester = userOf(2L, "requester");
        Map map = mapWithDefaultAuthority(MapAuthority.EDIT);
        // POST /api/map/{mapId}/share 가 만드는 행: 보낸 사람=요청자, 받는 사람=소유자
        MapInvitation joinRequest = pendingInvitation(map, requester, owner);
        setAuthenticatedUserId(owner.getId());

        given(userRepository.findById(owner.getId())).willReturn(Optional.of(owner));
        given(mapInvitationRepository.findByIdAndReceiverId(INVITATION_ID, owner.getId())).willReturn(Optional.of(joinRequest));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation(map, owner)));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(false);
        // 실제 DB 상태: 소유자는 이미 참여자다 (수정 전 코드는 이 값을 보고 MAP_PARTICIPATION_ALREADY_EXISTS로 실패)
        lenient().when(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, owner.getId())).thenReturn(true);

        mapService.acceptInvitation(INVITATION_ID);

        ArgumentCaptor<MapParticipation> captor = ArgumentCaptor.forClass(MapParticipation.class);
        verify(mapParticipationRepository, times(1)).save(captor.capture());
        MapParticipation saved = captor.getValue();
        Assertions.assertEquals(requester.getId(), saved.getUser().getId());
        Assertions.assertEquals(MapAuthority.EDIT, saved.getAuthority());
        Assertions.assertEquals(MapRole.MEMBER, saved.getRole());
        Assertions.assertEquals(InvitationStatus.ACCEPTED, joinRequest.getStatus());
    }

    @DisplayName("초대받은 사람이 초대를 수락하면 본인이 지도 기본 권한의 MEMBER로 추가된다")
    @Test
    void 초대_초대받은사람_수락_참여_테스트() {
        User owner = userOf(1L, "owner");
        User invitee = userOf(2L, "invitee");
        Map map = mapWithDefaultAuthority(MapAuthority.READ);
        // POST /api/map/{mapId}/invitation 이 만드는 행: 보낸 사람=소유자, 받는 사람=초대받은 사람
        MapInvitation invitation = pendingInvitation(map, owner, invitee);
        setAuthenticatedUserId(invitee.getId());

        given(userRepository.findById(invitee.getId())).willReturn(Optional.of(invitee));
        given(mapInvitationRepository.findByIdAndReceiverId(INVITATION_ID, invitee.getId())).willReturn(Optional.of(invitation));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation(map, owner)));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, invitee.getId())).willReturn(false);

        mapService.acceptInvitation(INVITATION_ID);

        ArgumentCaptor<MapParticipation> captor = ArgumentCaptor.forClass(MapParticipation.class);
        verify(mapParticipationRepository, times(1)).save(captor.capture());
        MapParticipation saved = captor.getValue();
        Assertions.assertEquals(invitee.getId(), saved.getUser().getId());
        // 수정 전 코드는 authority를 넣지 않아 null (NOT NULL 컬럼이라 실제 DB에서는 저장 실패)
        Assertions.assertEquals(MapAuthority.READ, saved.getAuthority());
        Assertions.assertEquals(MapRole.MEMBER, saved.getRole());
        Assertions.assertEquals(InvitationStatus.ACCEPTED, invitation.getStatus());
    }

    @DisplayName("받는 사람이 아닌 사용자는 남의 참여 요청을 수락할 수 없다 (MAP_INVITATION_NOT_EXISTS)")
    @Test
    void 참여요청_제3자_수락_거절_테스트() {
        User stranger = userOf(3L, "stranger");
        setAuthenticatedUserId(stranger.getId());

        given(userRepository.findById(stranger.getId())).willReturn(Optional.of(stranger));
        given(mapInvitationRepository.findByIdAndReceiverId(INVITATION_ID, stranger.getId())).willReturn(Optional.empty());

        MapInvitationExceptionHandler exception = Assertions.assertThrows(MapInvitationExceptionHandler.class,
                () -> mapService.acceptInvitation(INVITATION_ID));

        Assertions.assertEquals(ErrorStatus.MAP_INVITATION_NOT_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        verify(mapParticipationRepository, never()).save(any());
    }

    @DisplayName("요청자가 이미 지도에 참여 중이면 참여 요청 수락은 MAP_PARTICIPATION_ALREADY_EXISTS로 거절되고 요청은 대기 상태로 남는다")
    @Test
    void 참여요청_요청자_이미참여_예외_테스트() {
        User owner = userOf(1L, "owner");
        User requester = userOf(2L, "requester");
        Map map = mapWithDefaultAuthority(MapAuthority.EDIT);
        MapInvitation joinRequest = pendingInvitation(map, requester, owner);
        setAuthenticatedUserId(owner.getId());

        given(userRepository.findById(owner.getId())).willReturn(Optional.of(owner));
        given(mapInvitationRepository.findByIdAndReceiverId(INVITATION_ID, owner.getId())).willReturn(Optional.of(joinRequest));
        given(mapParticipationRepository.findByMapIdAndRole(MAP_ID, MapRole.OWNER)).willReturn(Optional.of(ownerParticipation(map, owner)));
        given(mapParticipationRepository.existsByMapIdAndUserId(MAP_ID, requester.getId())).willReturn(true);

        MapParticipationExceptionHandler exception = Assertions.assertThrows(MapParticipationExceptionHandler.class,
                () -> mapService.acceptInvitation(INVITATION_ID));

        Assertions.assertEquals(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS.getReason().getCode(), exception.getErrorReason().getCode());
        Assertions.assertEquals(InvitationStatus.PENDING, joinRequest.getStatus());
        verify(mapParticipationRepository, never()).save(any());
    }
}
