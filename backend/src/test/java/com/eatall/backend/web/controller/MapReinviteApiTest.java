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
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.FcmService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #181 강퇴·거절한 사용자 지도 재초대 (POST /api/map/{mapId}/invitation)
 * 같은 (지도, 보낸 사람, 받는 사람) 초대 기록이 ACCEPTED·DECLINED이고 받는 사람이 지금 참여 중이 아니면
 * 새 행을 만들지 않고 그 기록을 PENDING으로 되살린다(유일 제약 유지). PENDING이 이미 있으면 MAP_INVITATION400-3.
 * 실제 DB(H2)로 초대 → 수락/거절 → 강퇴 → 재초대 → 받은 목록 → 수락/거절 흐름을 확인한다.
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
@DisplayName("지도 재초대 API (#181)")
class MapReinviteApiTest {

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

    @Test
    @DisplayName("초대 수락 뒤 강퇴된 사용자를 다시 초대하면 OK200, 같은 초대 id가 PENDING이 되고 알림·받은 목록·재수락이 된다")
    void reinviteKickedMember() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("재초대 지도", owner);

        Long invitationId = inviteOk(owner, map, invitee);
        perform(get("/api/map/" + invitationId + "/accept"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), invitee.getId())).isTrue();

        perform(delete("/api/map/" + map.getId() + "/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), invitee.getId())).isFalse();

        // 재초대: 수정 전에는 MAP_INVITATION400-3
        invite(owner, map, invitee)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.invitations", hasSize(1)))
                .andExpect(jsonPath("$.result.invitations[0].mapInvitationId").value(invitationId))
                .andExpect(jsonPath("$.result.invitations[0].mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.invitations[0].receiverId").value(invitee.getId()))
                .andExpect(jsonPath("$.result.invitations[0].nickname").value(invitee.getNickname()))
                .andExpect(jsonPath("$.result.invitations[0].status").value("PENDING"));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(mapInvitationRepository.count()).isEqualTo(countBefore(1));

        // 첫 초대 + 재초대 = 같은 초대 id로 알림 2번
        verifyInvitationPush(invitee, invitationId, 2);

        receivedIds(invitee).andExpect(jsonPath("$.result.invitations[0].mapInvitationId").value(invitationId));

        // 되살린 초대를 수락하면 다시 참여된다 (MAP_INVITATION400-2로 막히지 않음)
        perform(get("/api/map/" + invitationId + "/accept"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), invitee.getId())).isTrue();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
    }

    @Test
    @DisplayName("초대를 거절한 사용자를 다시 초대하면 OK200, 같은 초대 id가 PENDING이 되고 알림·받은 목록·다시 거절이 된다")
    void reinviteDeclinedUser() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("거절 지도", owner);

        Long invitationId = inviteOk(owner, map, invitee);
        perform(get("/api/map/" + invitationId + "/reject"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);
        receivedIds(invitee).andExpect(jsonPath("$.result.invitations", hasSize(0)));

        invite(owner, map, invitee)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.invitations[0].mapInvitationId").value(invitationId))
                .andExpect(jsonPath("$.result.invitations[0].status").value("PENDING"));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        verifyInvitationPush(invitee, invitationId, 2);
        receivedIds(invitee)
                .andExpect(jsonPath("$.result.invitations", hasSize(1)))
                .andExpect(jsonPath("$.result.invitations[0].mapInvitationId").value(invitationId));

        // 다시 거절도 된다
        perform(get("/api/map/" + invitationId + "/reject"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }

    @Test
    @DisplayName("거절 뒤 다시 초대해 PENDING이 된 초대는 수락하면 지도에 참여된다")
    void reinvitedAfterDeclineCanBeAccepted() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("거절 후 수락 지도", owner);

        Long invitationId = inviteOk(owner, map, invitee);
        perform(get("/api/map/" + invitationId + "/reject"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        inviteOk(owner, map, invitee);

        perform(get("/api/map/" + invitationId + "/accept"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), invitee.getId())).isTrue();
    }

    @Test
    @DisplayName("답을 기다리는(PENDING) 초대가 이미 있으면 지금처럼 MAP_INVITATION400-3, 알림은 다시 가지 않는다")
    void pendingInvitationStillRejected() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("대기 지도", owner);

        Long invitationId = inviteOk(owner, map, invitee);

        invite(owner, map, invitee)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-3"))
                .andExpect(jsonPath("$.message").value("해당 지도에 이미 초대되었습니다."));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        verifyInvitationPush(invitee, invitationId, 1);
    }

    @Test
    @DisplayName("지금 지도에 참여 중인 사용자(수락한 초대 기록 있음)를 초대하면 지금처럼 MAP_PARTICIPANT400-2, 기록은 ACCEPTED 그대로")
    void currentMemberStillRejected() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("멤버 지도", owner);

        Long invitationId = inviteOk(owner, map, invitee);
        perform(get("/api/map/" + invitationId + "/accept"), invitee)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        invite(owner, map, invitee)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-2"));
        sync();
        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        verifyInvitationPush(invitee, invitationId, 1);
    }

    // ---- helpers ----

    private long baseCount = -1;

    private long countBefore(int added) {
        return baseCount + added;
    }

    private Long inviteOk(User owner, Map map, User invitee) throws Exception {
        if (baseCount < 0) {
            baseCount = mapInvitationRepository.count();
        }
        String body = invite(owner, map, invitee)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.invitations[0].status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        sync();
        JsonNode node = objectMapper.readTree(body);
        return node.path("result").path("invitations").get(0).path("mapInvitationId").asLong();
    }

    private ResultActions invite(User owner, Map map, User invitee) throws Exception {
        return perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner);
    }

    private ResultActions receivedIds(User user) throws Exception {
        return perform(get("/api/map/invitations/received"), user)
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private ResultActions perform(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request, User user) throws Exception {
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
        return mockMvc.perform(request.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private void verifyInvitationPush(User invitee, Long invitationId, int times) {
        verify(fcmService, times(times)).sendToUser(
                eq(NotificationType.MAP_INVITATION),
                argThat(receiver -> receiver != null && receiver.getId().equals(invitee.getId())),
                anyString(),
                anyString(),
                eq(invitationId),
                any());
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
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        sync();
        return saved;
    }
}
