package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #223 다시 초대하면 받은 초대 목록(GET /api/map/invitations/received)의 invitedAt·정렬이 다시 초대한 시각 기준.
 * #181에서 거절·강퇴 뒤 재초대는 같은 초대 행을 PENDING으로 되살리는데, 목록은 처음 초대 시각(createdAt)으로
 * invitedAt을 채우고 정렬했다. 초대 번호는 그대로이고, 처음 보내는 초대의 invitedAt·정렬은 바뀌지 않아야 한다.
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
@DisplayName("다시 초대한 초대의 invitedAt·정렬 (#223)")
class ReinviteInvitedAtApiTest {

    private static final String RECEIVED = "/api/map/invitations/received";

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
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FcmService fcmService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("거절한 초대를 다시 보내면 invitedAt이 다시 초대한 시각이고 목록 맨 위, 초대 번호는 그대로")
    void 거절_뒤_재초대는_다시_초대한_시각() throws Exception {
        User me = saveUser("me");
        User ownerA = saveUser("ownerA");
        User ownerB = saveUser("ownerB");
        Map mapA = saveMap("A 지도", ownerA);
        Map mapB = saveMap("B 지도", ownerB);

        Long reinvitedId = inviteOk(ownerA, mapA, me);
        perform(get("/api/map/" + reinvitedId + "/reject"), me)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        assertReinvitedOnTop(me, ownerA, mapA, ownerB, mapB, reinvitedId);
    }

    @Test
    @DisplayName("수락 뒤 강퇴된 사람을 다시 초대하면 invitedAt이 다시 초대한 시각이고 목록 맨 위, 초대 번호는 그대로")
    void 강퇴_뒤_재초대는_다시_초대한_시각() throws Exception {
        User me = saveUser("me");
        User ownerA = saveUser("ownerA");
        User ownerB = saveUser("ownerB");
        Map mapA = saveMap("A 지도", ownerA);
        Map mapB = saveMap("B 지도", ownerB);

        Long reinvitedId = inviteOk(ownerA, mapA, me);
        perform(get("/api/map/" + reinvitedId + "/accept"), me)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        perform(delete("/api/map/" + mapA.getId() + "/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(me.getId())))), ownerA)
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        assertReinvitedOnTop(me, ownerA, mapA, ownerB, mapB, reinvitedId);
    }

    @Test
    @DisplayName("처음 보내는 초대는 지금처럼 invitedAt = 처음 초대 시각(createdAt)이고 그 시각 최신순")
    void 처음_초대는_지금과_같다() throws Exception {
        User me = saveUser("me");
        User ownerA = saveUser("ownerA");
        User ownerB = saveUser("ownerB");
        User ownerC = saveUser("ownerC");
        Map mapA = saveMap("A 지도", ownerA);
        Map mapB = saveMap("B 지도", ownerB);
        Map mapC = saveMap("C 지도", ownerC);

        Long olderId = inviteOk(ownerA, mapA, me);
        Long newerId = inviteOk(ownerB, mapB, me);
        Long newestId = inviteOk(ownerC, mapC, me);
        // 처음 만든 행은 createdAt = updatedAt이다. 시각 차이를 분명히 하려고 둘 다 같은 값으로 옮긴다
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        setTimes(olderId, now.minusDays(3), now.minusDays(3));
        setTimes(newerId, now.minusDays(2), now.minusDays(2));
        sync();

        JsonNode invitations = received(me);
        assertThat(invitations).hasSize(3);
        // 방금 만든 초대(시각을 옮기지 않음)가 맨 위, 그다음 최신순
        assertThat(invitations.get(0).path("mapInvitationId").asLong()).isEqualTo(newestId);
        assertThat(invitations.get(1).path("mapInvitationId").asLong()).isEqualTo(newerId);
        assertThat(invitations.get(2).path("mapInvitationId").asLong()).isEqualTo(olderId);
        for (JsonNode item : invitations) {
            MapInvitation saved = mapInvitationRepository.findById(item.path("mapInvitationId").asLong()).orElseThrow();
            assertThat(LocalDateTime.parse(item.path("invitedAt").asText())).isEqualTo(saved.getCreatedAt());
        }
        assertThat(invitedAtOf(invitations.get(1))).isEqualTo(now.minusDays(2));
    }

    @Test
    @DisplayName("updatedAt이 비어 있는 옛 초대 행은 지금처럼 createdAt으로 invitedAt을 채우고 정렬한다")
    void updatedAt이_없는_옛_행은_createdAt_기준() throws Exception {
        User me = saveUser("me");
        User ownerA = saveUser("ownerA");
        User ownerB = saveUser("ownerB");
        Map mapA = saveMap("A 지도", ownerA);
        Map mapB = saveMap("B 지도", ownerB);

        Long legacyNewerId = inviteOk(ownerA, mapA, me);
        Long olderId = inviteOk(ownerB, mapB, me);
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        setTimes(legacyNewerId, now.minusDays(1), null);
        setTimes(olderId, now.minusDays(2), now.minusDays(2));
        sync();

        JsonNode invitations = received(me);
        assertThat(invitations).hasSize(2);
        assertThat(invitations.get(0).path("mapInvitationId").asLong()).isEqualTo(legacyNewerId);
        assertThat(invitedAtOf(invitations.get(0))).isEqualTo(now.minusDays(1));
        assertThat(invitations.get(1).path("mapInvitationId").asLong()).isEqualTo(olderId);
        assertThat(invitedAtOf(invitations.get(1))).isEqualTo(now.minusDays(2));
    }

    /**
     * 되살릴 초대(reinvitedId, A 지도)를 처음 초대 시각이 오래전인 것으로 옮기고, 그보다 나중에 받은 B 지도 초대를 둔 뒤
     * A를 다시 초대한다 → A가 맨 위, invitedAt = 다시 초대한 시각(= 행의 updatedAt), 번호 그대로, createdAt은 그대로.
     */
    private void assertReinvitedOnTop(User me, User ownerA, Map mapA, User ownerB, Map mapB, Long reinvitedId) throws Exception {
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        LocalDateTime firstInvitedAt = now.minusDays(10);
        setTimes(reinvitedId, firstInvitedAt, firstInvitedAt);

        Long otherId = inviteOk(ownerB, mapB, me);
        LocalDateTime otherInvitedAt = now.minusDays(5);
        setTimes(otherId, otherInvitedAt, otherInvitedAt);
        sync();

        LocalDateTime beforeReinvite = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
        Long idAfterReinvite = inviteOk(ownerA, mapA, me);
        assertThat(idAfterReinvite).isEqualTo(reinvitedId);

        JsonNode invitations = received(me);
        assertThat(invitations).hasSize(2);
        JsonNode top = invitations.get(0);
        assertThat(top.path("mapInvitationId").asLong()).isEqualTo(reinvitedId);
        LocalDateTime invitedAt = LocalDateTime.parse(top.path("invitedAt").asText());
        assertThat(invitedAt).isAfterOrEqualTo(beforeReinvite);

        MapInvitation saved = mapInvitationRepository.findById(reinvitedId).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(invitedAt).isEqualTo(saved.getUpdatedAt());
        assertThat(saved.getCreatedAt()).isEqualTo(firstInvitedAt); // 처음 초대 시각 기록은 지우지 않는다

        assertThat(invitations.get(1).path("mapInvitationId").asLong()).isEqualTo(otherId);
        assertThat(invitedAtOf(invitations.get(1))).isEqualTo(otherInvitedAt);
    }

    // ---- helpers ----

    private Long inviteOk(User owner, Map map, User invitee) throws Exception {
        String body = perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.invitations[0].status").value("PENDING"))
                .andReturn().getResponse().getContentAsString();
        sync();
        return objectMapper.readTree(body).path("result").path("invitations").get(0).path("mapInvitationId").asLong();
    }

    private static LocalDateTime invitedAtOf(JsonNode item) {
        return LocalDateTime.parse(item.path("invitedAt").asText());
    }

    private JsonNode received(User user) throws Exception {
        String body = perform(get(RECEIVED), user)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        sync();
        return objectMapper.readTree(body).path("result").path("invitations");
    }

    private ResultActions perform(MockHttpServletRequestBuilder request, User user) throws Exception {
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
        return mockMvc.perform(request.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk());
    }

    private void setTimes(Long invitationId, LocalDateTime createdAt, LocalDateTime updatedAt) {
        jdbcTemplate.update("UPDATE map_invitation SET created_at = ?, updated_at = ? WHERE id = ?",
                createdAt, updatedAt, invitationId);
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
