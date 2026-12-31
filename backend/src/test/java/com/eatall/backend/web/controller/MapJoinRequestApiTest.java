package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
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
import com.eatall.backend.service.FcmService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.hibernate.Hibernate;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #198 외부 지도 참여 요청: 받은 참여 요청 목록(GET /api/map/join-requests/received), 요청 규칙(POST /api/map/{mapId}/share),
 * 요청 취소(DELETE /api/map/{mapId}/share), 반대 방향 초대·요청 정리. 실제 DB(H2)로 JPQL과 상태 변화를 확인한다.
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@Transactional
@DisplayName("지도 참여 요청 API (#198)")
class MapJoinRequestApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private MapInvitationRepository mapInvitationRepository;
    @Autowired
    private MapParticipationRepository mapParticipationRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FcmService fcmService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    // ===== 1. 받은 참여 요청 목록 =====

    @Test
    @DisplayName("소유자는 자기 지도에 온 대기 중 참여 요청을 7개 항목과 함께 요청 시각 최신순으로 본다")
    void 소유자_받은_참여요청_목록_항목_정렬() throws Exception {
        User owner = saveUser("owner");
        User older = saveUser("older");
        User newer = saveUser("newer");
        Map map = saveMap("성수 맛집", owner);

        Long olderId = requestOk(older, map);
        Long newerId = requestOk(newer, map);
        setUpdatedAt(olderId, LocalDateTime.of(2026, 12, 1, 10, 0, 0));
        setUpdatedAt(newerId, LocalDateTime.of(2026, 12, 2, 10, 0, 0));

        joinRequests(owner)
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.joinRequests", hasSize(2)))
                .andExpect(jsonPath("$.result.joinRequests[0].mapInvitationId").value(newerId))
                .andExpect(jsonPath("$.result.joinRequests[0].mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.joinRequests[0].title").value("성수 맛집"))
                .andExpect(jsonPath("$.result.joinRequests[0].requesterId").value(newer.getId()))
                .andExpect(jsonPath("$.result.joinRequests[0].requesterNickname").value(newer.getNickname()))
                .andExpect(jsonPath("$.result.joinRequests[0].requesterProfileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.joinRequests[0].requesterProfileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.joinRequests[0].requestedAt").value("2026-12-02T10:00:00"))
                .andExpect(jsonPath("$.result.joinRequests[1].mapInvitationId").value(olderId))
                .andExpect(jsonPath("$.result.joinRequests[1].requestedAt").value("2026-12-01T10:00:00"));
    }

    @Test
    @DisplayName("내가 받은 초대와 남의 지도에 온 요청은 받은 참여 요청 목록에 나오지 않는다")
    void 내가_OWNER가_아닌_지도_요청과_받은_초대는_목록에_없음() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        User other = saveUser("other");
        Map map = saveMap("초대 지도", owner);
        Map otherMap = saveMap("남의 지도", other);

        inviteOk(owner, map, invitee);     // invitee가 받은 초대
        requestOk(invitee, otherMap);      // other가 받은 참여 요청

        joinRequests(invitee).andExpect(jsonPath("$.result.joinRequests", hasSize(0)));
        joinRequests(owner).andExpect(jsonPath("$.result.joinRequests", hasSize(0)));
        joinRequests(other).andExpect(jsonPath("$.result.joinRequests", hasSize(1)));
    }

    @Test
    @DisplayName("거절·수락·취소된 요청과 이미 참여 중인 요청자의 요청은 목록에 없다")
    void 거절_수락_취소된_요청과_이미_참여중인_요청자는_목록에_없음() throws Exception {
        User owner = saveUser("owner");
        User declined = saveUser("declined");
        User accepted = saveUser("accepted");
        User canceled = saveUser("canceled");
        User member = saveUser("member");
        User waiting = saveUser("waiting");
        Map map = saveMap("필터 지도", owner);

        Long declinedId = requestOk(declined, map);
        ok(perform(get("/api/map/" + declinedId + "/reject"), owner));
        Long acceptedId = requestOk(accepted, map);
        ok(perform(get("/api/map/" + acceptedId + "/accept"), owner));
        requestOk(canceled, map);
        ok(perform(delete("/api/map/" + map.getId() + "/share"), canceled));
        requestOk(member, map);
        // 다른 경로로 이미 참여자가 된 경우(데이터 직접 추가)
        mapParticipationRepository.save(MapParticipation.builder()
                .map(mapRepository.findById(map.getId()).orElseThrow())
                .user(userRepository.findById(member.getId()).orElseThrow())
                .role(MapRole.MEMBER).authority(MapAuthority.READ).build());
        sync();
        Long waitingId = requestOk(waiting, map);

        joinRequests(owner)
                .andExpect(jsonPath("$.result.joinRequests", hasSize(1)))
                .andExpect(jsonPath("$.result.joinRequests[0].mapInvitationId").value(waitingId));
    }

    @Test
    @DisplayName("거절 뒤 하루가 지나 다시 요청하면 같은 요청 번호가 되살아나고 requestedAt은 되살린 시각이다")
    void 되살린_요청은_requestedAt이_되살린_시각() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("되살림 지도", owner);

        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner));
        setUpdatedAt(requestId, LocalDateTime.now().minusHours(25));
        LocalDateTime createdAt = mapInvitationRepository.findById(requestId).orElseThrow().getCreatedAt();
        LocalDateTime before = LocalDateTime.now().minusMinutes(1);

        share(requester, map).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        MapInvitation revived = mapInvitationRepository.findById(requestId).orElseThrow();
        assertThat(revived.getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(revived.getCreatedAt()).isEqualTo(createdAt);
        String body = joinRequests(owner)
                .andExpect(jsonPath("$.result.joinRequests", hasSize(1)))
                .andExpect(jsonPath("$.result.joinRequests[0].mapInvitationId").value(requestId))
                .andReturn().getResponse().getContentAsString();
        LocalDateTime requestedAt = LocalDateTime.parse(
                objectMapper.readTree(body).at("/result/joinRequests/0/requestedAt").asText());
        assertThat(requestedAt).isAfter(before);
    }

    @Test
    @DisplayName("토큰 없이 받은 참여 요청 목록을 부르면 401 USER400-4")
    void 토큰없이_조회하면_401_USER400_4() throws Exception {
        mockMvc.perform(get("/api/map/join-requests/received"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
    }

    @Test
    @DisplayName("받은 참여 요청 목록의 SQL 수는 요청 1건과 3건이 같다 (N+1 없음)")
    void 목록_조회_쿼리_수_고정() throws Exception {
        User owner1 = saveUser("owner1");
        Map map1 = saveMap("한 건 지도", owner1);
        requestOk(saveUser("r1"), map1);

        User owner3 = saveUser("owner3");
        Map map3a = saveMap("세 건 지도 A", owner3);
        Map map3b = saveMap("세 건 지도 B", owner3);
        requestOk(saveUser("r2"), map3a);
        requestOk(saveUser("r3"), map3a);
        requestOk(saveUser("r4"), map3b);

        long one = statementsFor(owner1, 1);
        long three = statementsFor(owner3, 3);
        assertThat(one).isPositive();
        assertThat(three).isEqualTo(one);
    }

    @Test
    @DisplayName("받은 초대 목록(GET /api/map/invitations/received)에는 지금처럼 참여 요청이 섞이지 않는다")
    void 받은_초대_목록에_참여요청이_섞이지_않음_기존유지() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("섞임 확인 지도", owner);
        requestOk(requester, map);

        ok(perform(get("/api/map/invitations/received"), owner)).andExpect(jsonPath("$.result.invitations", hasSize(0)));
        ok(perform(get("/api/map/invitations/received"), requester)).andExpect(jsonPath("$.result.invitations", hasSize(0)));
    }

    // ===== 2. 알림 =====

    @Test
    @DisplayName("요청·수락 알림에 넘기는 받는 사람(User)은 초기화된 엔티티다 (@Async 스레드에서 지연 로딩 오류 방지)")
    void 알림에_넘기는_User가_초기화된_엔티티() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("알림 지도", owner);

        Long requestId = requestOk(requester, map);
        ArgumentCaptor<User> ownerCaptor = ArgumentCaptor.forClass(User.class);
        verify(fcmService).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST), ownerCaptor.capture(),
                eq(requester.getNickname()), eq("알림 지도"), eq(requestId), any());
        assertThat(Hibernate.isInitialized(ownerCaptor.getValue())).isTrue();
        assertThat(ownerCaptor.getValue().getId()).isEqualTo(owner.getId());

        ok(perform(get("/api/map/" + requestId + "/accept"), owner));
        ArgumentCaptor<User> requesterCaptor = ArgumentCaptor.forClass(User.class);
        verify(fcmService).sendToUser(eq(NotificationType.MAP_JOIN_ACCEPTED), requesterCaptor.capture(),
                eq(owner.getNickname()), eq("알림 지도"), eq(requestId), any());
        assertThat(Hibernate.isInitialized(requesterCaptor.getValue())).isTrue();
        assertThat(requesterCaptor.getValue().getId()).isEqualTo(requester.getId());
    }

    @Test
    @DisplayName("참여 요청 거절·취소에는 알림이 없다")
    void 거절_취소는_알림_없음() throws Exception {
        User owner = saveUser("owner");
        User a = saveUser("a");
        User b = saveUser("b");
        Map map = saveMap("무알림 지도", owner);

        Long aId = requestOk(a, map);
        ok(perform(get("/api/map/" + aId + "/reject"), owner));
        requestOk(b, map);
        ok(perform(delete("/api/map/" + map.getId() + "/share"), b));

        verify(fcmService, times(2)).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST), any(), anyString(), anyString(), any(), any());
        verify(fcmService, never()).sendToUser(eq(NotificationType.MAP_JOIN_ACCEPTED), any(), anyString(), anyString(), any(), any());
    }

    // ===== 3·4. 요청 규칙 =====

    @Test
    @DisplayName("대기 중 요청이 있으면 MAP_INVITATION400-3")
    void 대기중_요청이_있으면_MAP_INVITATION400_3() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("대기 지도", owner);
        requestOk(requester, map);

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-3"));
    }

    @Test
    @DisplayName("거절 직후(24시간 안) 다시 요청하면 MAP_INVITATION400-5, 하루가 지나면 같은 번호로 다시 요청된다")
    void 거절_24시간_안_400_5_뒤에는_같은_id_PENDING() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("거절 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner));

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-5"))
                .andExpect(jsonPath("$.message").value("거절된 참여 요청은 하루가 지난 뒤 다시 보낼 수 있습니다."));
        sync();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);

        setUpdatedAt(requestId, LocalDateTime.now().minusHours(24).minusMinutes(1));
        long count = mapInvitationRepository.count();
        share(requester, map).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(mapInvitationRepository.count()).isEqualTo(count);
        verify(fcmService, times(2)).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST),
                argThat(u -> u != null && u.getId().equals(owner.getId())), anyString(), anyString(), eq(requestId), any());
    }

    @Test
    @DisplayName("참여 요청으로 들어왔다가 강퇴된 사용자는 대기 없이 같은 번호로 다시 요청할 수 있다")
    void 강퇴된_뒤_재요청_같은_id_PENDING() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("강퇴 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/accept"), owner));
        kick(owner, map, requester);

        share(requester, map).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        joinRequests(owner).andExpect(jsonPath("$.result.joinRequests[0].mapInvitationId").value(requestId));
    }

    @Test
    @DisplayName("이미 참여 중인 지도에 요청하면 MAP_PARTICIPANT400-2, 기록·알림이 생기지 않는다")
    void 멤버가_참여요청하면_MAP_PARTICIPANT400_2() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("멤버 지도", owner);
        Long invitationId = inviteOk(owner, map, member);
        ok(perform(get("/api/map/" + invitationId + "/accept"), member));
        long count = mapInvitationRepository.count();

        share(member, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-2"));
        sync();
        assertThat(mapInvitationRepository.count()).isEqualTo(count);
        verify(fcmService, never()).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST), any(), anyString(), anyString(), any(), any());
    }

    // ===== 5. 취소 =====

    @Test
    @DisplayName("요청자가 대기 중 요청을 취소하면 기록이 지워지고, 바로 다시 요청할 수 있으며 소유자 지도 목록 requestStatus는 NONE")
    void 요청자가_대기중_요청_취소하면_행_삭제_목록에서_빠짐() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("취소 지도", owner);
        Long requestId = requestOk(requester, map);

        ok(perform(delete("/api/map/" + map.getId() + "/share"), requester))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));
        sync();
        assertThat(mapInvitationRepository.findById(requestId)).isEmpty();
        joinRequests(owner).andExpect(jsonPath("$.result.joinRequests", hasSize(0)));
        ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), requester))
                .andExpect(jsonPath("$.result.maps[0].requestStatus").value("NONE"));

        // 취소된 요청을 소유자가 수락하면 MAP_INVITATION400-1
        ok(perform(get("/api/map/" + requestId + "/accept"), owner))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-1"));

        // 바로 다시 요청 가능 (대기 없음)
        requestOk(requester, map);
    }

    @Test
    @DisplayName("소유자나 요청하지 않은 사람이 취소하면 MAP_INVITATION400-1, 요청은 그대로")
    void 소유자나_제3자가_취소하면_MAP_INVITATION400_1() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        User stranger = saveUser("stranger");
        Map map = saveMap("남 취소 지도", owner);
        Long requestId = requestOk(requester, map);

        ok(perform(delete("/api/map/" + map.getId() + "/share"), owner))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-1"));
        ok(perform(delete("/api/map/" + map.getId() + "/share"), stranger))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-1"));
        sync();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
    }

    @Test
    @DisplayName("이미 처리된(거절) 요청은 취소할 수 없다: MAP_INVITATION400-2")
    void 처리된_요청_취소는_MAP_INVITATION400_2() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("처리 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner));

        ok(perform(delete("/api/map/" + map.getId() + "/share"), requester))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-2"));
        sync();
        assertThat(mapInvitationRepository.findById(requestId)).isPresent();
    }

    // ===== 6. 반대 방향 =====

    @Test
    @DisplayName("소유자가 참여 요청을 수락하면 반대쪽 대기 초대가 ACCEPTED로 닫힌다")
    void 요청_수락시_반대쪽_대기초대가_ACCEPTED() throws Exception {
        User owner = saveUser("owner");
        User user = saveUser("user");
        Map map = saveMap("양방향 지도1", owner);
        Long invitationId = inviteOk(owner, map, user);
        Long requestId = requestOk(user, map);

        ok(perform(get("/api/map/" + requestId + "/accept"), owner)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), user.getId())).isTrue();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
    }

    @Test
    @DisplayName("초대받은 사람이 초대를 수락하면 반대쪽 대기 참여 요청이 ACCEPTED로 닫히고 알림은 없다")
    void 초대_수락시_반대쪽_대기요청이_ACCEPTED() throws Exception {
        User owner = saveUser("owner");
        User user = saveUser("user");
        Map map = saveMap("양방향 지도2", owner);
        Long invitationId = inviteOk(owner, map, user);
        Long requestId = requestOk(user, map);

        ok(perform(get("/api/map/" + invitationId + "/accept"), user)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verify(fcmService, never()).sendToUser(eq(NotificationType.MAP_JOIN_ACCEPTED), any(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("요청으로 들어온 뒤 강퇴되면 예전 초대가 받은 초대 목록에 다시 보이지 않고, 재초대는 #181대로 같은 초대를 되살린다")
    void 요청으로_들어온_뒤_강퇴되면_예전_초대가_다시_안보임_재초대는_되살림() throws Exception {
        User owner = saveUser("owner");
        User user = saveUser("user");
        Map map = saveMap("양방향 지도3", owner);
        Long invitationId = inviteOk(owner, map, user);
        Long requestId = requestOk(user, map);
        ok(perform(get("/api/map/" + requestId + "/accept"), owner));
        kick(owner, map, user);

        ok(perform(get("/api/map/invitations/received"), user)).andExpect(jsonPath("$.result.invitations", hasSize(0)));
        joinRequests(owner).andExpect(jsonPath("$.result.joinRequests", hasSize(0)));

        String body = ok(perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(user.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(objectMapper.readTree(body).at("/result/invitations/0/mapInvitationId").asLong()).isEqualTo(invitationId);
    }

    @Test
    @DisplayName("한쪽을 거절하면 반대쪽은 그대로 대기 상태다")
    void 한쪽_거절은_반대쪽_그대로() throws Exception {
        User owner = saveUser("owner");
        User user = saveUser("user");
        Map map = saveMap("양방향 지도4", owner);
        Long invitationId = inviteOk(owner, map, user);
        Long requestId = requestOk(user, map);

        ok(perform(get("/api/map/" + requestId + "/reject"), owner));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }

    // ---- helpers ----

    private Long requestOk(User requester, Map map) throws Exception {
        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));
        sync();
        User owner = mapParticipationRepository.findByMapIdAndRole(map.getId(), MapRole.OWNER).orElseThrow().getUser();
        return mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), requester.getId(), owner.getId())
                .orElseThrow().getId();
    }

    private ResultActions share(User requester, Map map) throws Exception {
        return perform(post("/api/map/" + map.getId() + "/share"), requester);
    }

    private Long inviteOk(User owner, Map map, User invitee) throws Exception {
        String body = ok(perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        sync();
        JsonNode node = objectMapper.readTree(body);
        return node.path("result").path("invitations").get(0).path("mapInvitationId").asLong();
    }

    private void kick(User owner, Map map, User member) throws Exception {
        ok(perform(delete("/api/map/" + map.getId() + "/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(member.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), member.getId())).isFalse();
    }

    private ResultActions joinRequests(User user) throws Exception {
        return ok(perform(get("/api/map/join-requests/received"), user))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private long statementsFor(User owner, int expectedSize) throws Exception {
        Statistics statistics = entityManager.getEntityManagerFactory().unwrap(SessionFactory.class).getStatistics();
        boolean wasEnabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        try {
            sync();
            statistics.clear();
            joinRequests(owner).andExpect(jsonPath("$.result.joinRequests", hasSize(expectedSize)));
            return statistics.getPrepareStatementCount();
        } finally {
            statistics.setStatisticsEnabled(wasEnabled);
        }
    }

    private void setUpdatedAt(Long invitationId, LocalDateTime updatedAt) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE map_invitation SET updated_at = :t WHERE id = :id")
                .setParameter("t", updatedAt)
                .setParameter("id", invitationId)
                .executeUpdate();
        entityManager.clear();
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, User user) throws Exception {
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    private ResultActions ok(ResultActions actions) throws Exception {
        return actions.andExpect(status().isOk());
    }

    private void sync() {
        entityManager.flush();
        entityManager.clear();
    }

    private User saveUser(String name) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    private Map saveMap(String title, User owner) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .discoverable(true) // #221: 참여 요청은 찾기를 켠 지도에만 보낼 수 있다
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        sync();
        return saved;
    }
}
