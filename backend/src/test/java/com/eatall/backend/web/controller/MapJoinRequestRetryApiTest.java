package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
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
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasKey;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #221 남의 지도 목록(GET /api/map/owners/{ownerId}/maps)의 거절 뒤 다시 요청할 수 있는 시각.
 * 24시간 안: requestStatus DECLINED + requestRetryAvailableAt(거절 시각 + 24시간). 지나면: NONE + null이고 실제 재요청도 성공.
 * 과거 시각은 네이티브 UPDATE로 updated_at을 바꿔 만든다(auditing을 타지 않음).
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
@DisplayName("거절 뒤 다시 요청할 수 있는 시각 (#221)")
class MapJoinRequestRetryApiTest {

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
    @DisplayName("거절된 지 24시간 안이면 requestStatus DECLINED이고 requestRetryAvailableAt은 거절 시각 + 24시간이다. 그때 다시 요청하면 400-5")
    void 거절_24시간_안은_DECLINED와_시각() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("거절 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner)).andExpect(jsonPath("$.isSuccess").value(true));
        LocalDateTime declinedAt = LocalDateTime.now().minusHours(1).truncatedTo(ChronoUnit.SECONDS);
        setUpdatedAt(requestId, declinedAt);

        JsonNode item = ownerMapItem(requester, owner, map);
        assertThat(item.path("requestStatus").asText()).isEqualTo("DECLINED");
        assertThat(LocalDateTime.parse(item.path("requestRetryAvailableAt").asText())).isEqualTo(declinedAt.plusHours(24));

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-5"));
    }

    @Test
    @DisplayName("거절 직후(소유자가 지금 거절)에도 시각이 나오고 지금보다 뒤다")
    void 거절_직후_시각() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("방금 거절 지도", owner);
        Long requestId = requestOk(requester, map);
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        JsonNode item = ownerMapItem(requester, owner, map);
        assertThat(item.path("requestStatus").asText()).isEqualTo("DECLINED");
        LocalDateTime retryAt = LocalDateTime.parse(item.path("requestRetryAvailableAt").asText());
        LocalDateTime declinedAt = mapInvitationRepository.findById(requestId).orElseThrow().getUpdatedAt();
        assertThat(retryAt).isEqualTo(declinedAt.plusHours(24)).isAfter(before.plusHours(24));
    }

    @Test
    @DisplayName("거절된 지 24시간이 지나면 requestStatus NONE, requestRetryAvailableAt null이고 실제로 다시 요청된다")
    void 거절_24시간_지나면_NONE과_null_재요청_성공() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("하루 지난 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner));
        setUpdatedAt(requestId, LocalDateTime.now().minusHours(24).minusSeconds(5));

        JsonNode item = ownerMapItem(requester, owner, map);
        assertThat(item.path("requestStatus").asText()).isEqualTo("NONE");
        assertThat(item.has("requestRetryAvailableAt")).isTrue();
        assertThat(item.path("requestRetryAvailableAt").isNull()).isTrue();
        // DB 값은 그대로 DECLINED (목록 표시만 NONE)
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);

        share(requester, map).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(requestId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);
        assertThat(ownerMapItem(requester, owner, map).path("requestStatus").asText()).isEqualTo("PENDING");
    }

    @Test
    @DisplayName("24시간이 되기 1분 전이면 아직 DECLINED이고 다시 요청하면 400-5")
    void 거절_24시간_직전은_DECLINED() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("직전 지도", owner);
        Long requestId = requestOk(requester, map);
        ok(perform(get("/api/map/" + requestId + "/reject"), owner));
        setUpdatedAt(requestId, LocalDateTime.now().minusHours(23).minusMinutes(59));

        assertThat(ownerMapItem(requester, owner, map).path("requestStatus").asText()).isEqualTo("DECLINED");
        share(requester, map).andExpect(jsonPath("$.code").value("MAP_INVITATION400-5"));
    }

    @Test
    @DisplayName("요청 없음·대기·수락(참여 중)·강퇴 뒤에는 requestRetryAvailableAt이 null이고 requestStatus는 지금과 같다")
    void 거절_아닌_상태는_시각_null() throws Exception {
        User owner = saveUser("owner");
        User none = saveUser("none");
        User pending = saveUser("pending");
        User accepted = saveUser("accepted");
        User kicked = saveUser("kicked");
        Map map = saveMap("상태 지도", owner);
        requestOk(pending, map);
        Long acceptedId = requestOk(accepted, map);
        ok(perform(get("/api/map/" + acceptedId + "/accept"), owner));
        Long kickedId = requestOk(kicked, map);
        ok(perform(get("/api/map/" + kickedId + "/accept"), owner));
        ok(perform(delete("/api/map/" + map.getId() + "/members")
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(kicked.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        assertStatus(none, owner, map, "NONE");
        assertStatus(pending, owner, map, "PENDING");
        assertStatus(accepted, owner, map, "ACCEPTED");
        assertStatus(kicked, owner, map, "ACCEPTED"); // 강퇴 뒤 표시는 이번에 바꾸지 않음(PL 결정 Q4)
    }

    @Test
    @DisplayName("남의 지도 목록 항목마다 requestRetryAvailableAt 키가 있다")
    void 모든_항목에_키() throws Exception {
        User owner = saveUser("owner");
        User viewer = saveUser("viewer");
        saveMap("지도1", owner);
        saveMap("지도2", owner);

        ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), viewer))
                .andExpect(jsonPath("$.result.maps[*]", everyItem(hasKey("requestRetryAvailableAt"))));
    }

    // ---- helpers ----

    private void assertStatus(User viewer, User owner, Map map, String expected) throws Exception {
        JsonNode item = ownerMapItem(viewer, owner, map);
        assertThat(item.path("requestStatus").asText()).as(viewer.getNickname()).isEqualTo(expected);
        assertThat(item.has("requestRetryAvailableAt")).isTrue();
        assertThat(item.path("requestRetryAvailableAt").isNull()).as(viewer.getNickname()).isTrue();
    }

    private JsonNode ownerMapItem(User viewer, User owner, Map map) throws Exception {
        String body = ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), viewer))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        for (JsonNode item : objectMapper.readTree(body).at("/result/maps")) {
            if (item.path("mapId").asLong() == map.getId()) {
                return item;
            }
        }
        throw new AssertionError("목록에 지도 없음: " + map.getId());
    }

    private ResultActions share(User requester, Map map) throws Exception {
        return ok(perform(post("/api/map/" + map.getId() + "/share"), requester));
    }

    private Long requestOk(User requester, Map map) throws Exception {
        share(requester, map).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        User owner = mapParticipationRepository.findByMapIdAndRole(map.getId(), MapRole.OWNER).orElseThrow().getUser();
        return mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), requester.getId(), owner.getId())
                .orElseThrow().getId();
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
                .discoverable(true)
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        sync();
        return saved;
    }
}
