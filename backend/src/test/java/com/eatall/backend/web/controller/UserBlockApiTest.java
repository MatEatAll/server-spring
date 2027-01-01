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
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserBlockRepository;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 사용자 차단 (두 번째 PR): 차단·풀기·목록 API, 차단 때 상대가 나에게 보낸 대기 초대·참여 요청 닫기,
 * 나를 차단한 사람을 초대·그 사람 지도에 참여 요청·초대 링크 참여 막기(MAP_INVITATION400-6 / MAP_INVITE_LINK400-4).
 * 실제 DB(H2)로 JPQL과 상태 변화를 확인한다.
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
@DisplayName("사용자 차단 API (#204)")
class UserBlockApiTest {

    private static final String BLOCKS = "/api/user/blocks";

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
    private UserBlockRepository userBlockRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FcmService fcmService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    // ===== 1. 차단·풀기·목록 =====

    @Test
    @DisplayName("토큰 없이 차단·풀기·목록을 부르면 401 COMMON401")
    void 토큰_없이_401() throws Exception {
        mockMvc.perform(post(BLOCKS + "/1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(delete(BLOCKS + "/1")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(get(BLOCKS)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    @DisplayName("차단하면 blockedUserId·blockedAt을 주고, 다시 차단해도 같은 값으로 성공한다(멱등). 풀기도 두 번 성공한다")
    void 차단_풀기_멱등() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        String first = block(me, target)
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.blockedUserId").value(target.getId()))
                .andExpect(jsonPath("$.result.blockedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        sync();
        String second = block(me, target)
                .andExpect(jsonPath("$.code").value("OK200"))
                .andReturn().getResponse().getContentAsString();

        // 처음 응답은 저장 직전 값(소수 초 자릿수가 DB와 다를 수 있음)이라 초 단위까지 비교한다
        assertThat(objectMapper.readTree(second).at("/result/blockedAt").asText().substring(0, 19))
                .isEqualTo(objectMapper.readTree(first).at("/result/blockedAt").asText().substring(0, 19));
        assertThat(userBlockRepository.findAll().stream()
                .filter(b -> b.getBlocker().getId().equals(me.getId()))).hasSize(1);

        unblock(me, target).andExpect(jsonPath("$.code").value("OK200"));
        unblock(me, target).andExpect(jsonPath("$.code").value("OK200"));
        sync();
        assertThat(userBlockRepository.existsByBlockerIdAndBlockedId(me.getId(), target.getId())).isFalse();
    }

    @Test
    @DisplayName("차단하지 않은 사람을 풀어도 성공한다")
    void 차단하지_않은_사람_풀기_성공() throws Exception {
        User me = saveUser("me");
        User other = saveUser("other");

        unblock(me, other)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));
    }

    @Test
    @DisplayName("내가 차단한 목록: userId·nickname·profileImage·blockedAt, 차단 시각 최신순, 남이 차단한 것은 안 나옴")
    void 차단_목록_항목_최신순() throws Exception {
        User me = saveUser("me");
        User older = saveUser("older");
        User newer = saveUser("newer");
        User stranger = saveUser("stranger");

        ok(block(me, older));
        ok(block(me, newer));
        ok(block(stranger, me));
        sync();
        setBlockedAt(me, older, LocalDateTime.of(2026, 12, 1, 10, 0, 0));
        setBlockedAt(me, newer, LocalDateTime.of(2026, 12, 2, 10, 0, 0));

        ok(perform(get(BLOCKS), me))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.blockedUsers", hasSize(2)))
                .andExpect(jsonPath("$.result.blockedUsers[0].userId").value(newer.getId()))
                .andExpect(jsonPath("$.result.blockedUsers[0].nickname").value(newer.getNickname()))
                .andExpect(jsonPath("$.result.blockedUsers[0].profileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.blockedUsers[0].profileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.blockedUsers[0].blockedAt").value("2026-12-02T10:00:00"))
                .andExpect(jsonPath("$.result.blockedUsers[1].userId").value(older.getId()))
                .andExpect(jsonPath("$.result.blockedUsers[1].blockedAt").value("2026-12-01T10:00:00"));
    }

    @Test
    @DisplayName("차단한 적 없으면 빈 목록")
    void 차단_목록_빈_배열() throws Exception {
        User me = saveUser("me");

        ok(perform(get(BLOCKS), me))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.blockedUsers", hasSize(0)));
    }

    @Test
    @DisplayName("자기 자신을 차단하면 BLOCK400-1, 저장 안 함")
    void 자기자신_차단_BLOCK400_1() throws Exception {
        User me = saveUser("me");

        ok(perform(post(BLOCKS + "/" + me.getId()), me))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("BLOCK400-1"))
                .andExpect(jsonPath("$.message").value("자기 자신은 차단할 수 없습니다."));
        assertThat(userBlockRepository.existsByBlockerIdAndBlockedId(me.getId(), me.getId())).isFalse();
    }

    @Test
    @DisplayName("없는 사용자를 차단하면 USER400-1")
    void 없는_사용자_차단_USER400_1() throws Exception {
        User me = saveUser("me");

        ok(perform(post(BLOCKS + "/999999999"), me))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-1"));
    }

    // ===== 2. 차단 때 상대가 보낸 대기 기록 닫기 =====

    @Test
    @DisplayName("차단하면 그 사람이 나에게 보낸 대기 초대·참여 요청은 DECLINED가 되고, 내가 그 사람에게 보낸 대기 초대는 그대로다")
    void 차단하면_그사람이_보낸_대기_초대_요청이_DECLINED() throws Exception {
        User me = saveUser("me");
        User x = saveUser("x");
        Map xMap = saveMap("x의 지도", x);
        Map myMap = saveMap("내 지도", me);
        Map myMap2 = saveMap("내 둘째 지도", me);

        Long invitationFromX = inviteOk(x, xMap, me);   // x → 나 초대
        Long requestFromX = requestOk(x, myMap);        // x → 내 지도 참여 요청 (받는 사람 = 나)
        Long myInvitation = inviteOk(me, myMap2, x);    // 나 → x 초대 (내가 보낸 것)

        ok(block(me, x));
        sync();

        assertThat(statusOf(invitationFromX)).isEqualTo(InvitationStatus.DECLINED);
        assertThat(statusOf(requestFromX)).isEqualTo(InvitationStatus.DECLINED);
        assertThat(statusOf(myInvitation)).isEqualTo(InvitationStatus.PENDING);

        // 받은 초대·받은 참여 요청 목록에서도 사라진다
        ok(perform(get("/api/map/invitations/received"), me))
                .andExpect(jsonPath("$.result.invitations", hasSize(0)));
        ok(perform(get("/api/map/join-requests/received"), me))
                .andExpect(jsonPath("$.result.joinRequests", hasSize(0)));
    }

    // ===== 3. 초대·참여 요청·수락 막기 =====

    @Test
    @DisplayName("받는 사람 중 나(소유자)를 차단한 사람이 있으면 MAP_INVITATION400-6이고 아무도 초대되지 않는다(전체 롤백)")
    void 나를_차단한_사람을_초대하면_MAP_INVITATION400_6_전체롤백() throws Exception {
        User owner = saveUser("owner");
        User okUser = saveUser("ok");
        User blocker = saveUser("blocker");
        Map map = saveMap("초대 지도", owner);
        ok(block(blocker, owner));
        sync();

        invite(owner, map, List.of(okUser.getId(), blocker.getId()))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"))
                .andExpect(jsonPath("$.message").value("초대하거나 참여를 요청할 수 없는 사용자입니다."));
        sync();

        assertThat(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), owner.getId(), okUser.getId())).isEmpty();
        assertThat(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), owner.getId(), blocker.getId())).isEmpty();
    }

    @Test
    @DisplayName("지도 소유자가 나를 차단했으면 그 지도에 참여 요청할 때 MAP_INVITATION400-6이고 요청이 저장되지 않는다")
    void 나를_차단한_소유자_지도에_요청하면_MAP_INVITATION400_6() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("요청 지도", owner);
        ok(block(owner, requester));
        sync();

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));
        sync();

        assertThat(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), requester.getId(), owner.getId())).isEmpty();
    }

    @Test
    @DisplayName("차단 때 거절로 닫힌 참여 요청도, 다시 보내면 24시간 대기(400-5)가 아니라 MAP_INVITATION400-6")
    void 차단으로_닫힌_요청_재요청도_MAP_INVITATION400_6() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("요청 지도", owner);
        requestOk(requester, map);
        ok(block(owner, requester));
        sync();

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));
    }

    @Test
    @DisplayName("반대 방향은 막지 않는다: 내가 차단한 사람을 내가 초대하거나 그 사람 지도에 내가 요청하는 것은 성공 (PL 결정 3)")
    void 내가_차단한_사람에게_다가가는_것은_막지_않음() throws Exception {
        User me = saveUser("me");
        User blocked = saveUser("blocked");
        Map myMap = saveMap("내 지도", me);
        Map blockedMap = saveMap("상대 지도", blocked);
        ok(block(me, blocked));
        sync();

        inviteOk(me, myMap, blocked);
        requestOk(me, blockedMap);
    }

    @Test
    @DisplayName("차단을 풀면 다시 초대·참여 요청할 수 있다")
    void 차단_풀면_다시_초대_요청_가능() throws Exception {
        User owner = saveUser("owner");
        User other = saveUser("other");
        Map ownerMap = saveMap("소유자 지도", owner);
        Map otherMap = saveMap("상대 지도", other);
        ok(block(other, owner));
        sync();
        invite(owner, ownerMap, List.of(other.getId())).andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));
        share(owner, otherMap).andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));

        ok(unblock(other, owner));
        sync();

        inviteOk(owner, ownerMap, other);
        requestOk(owner, otherMap);
    }

    @Test
    @DisplayName("수락 방어: 내가 차단한 사람이 보낸 대기 기록을 수락하면 MAP_INVITATION400-6이고 참여되지 않는다")
    void 내가_차단한_사람의_대기_기록_수락은_MAP_INVITATION400_6() throws Exception {
        User me = saveUser("me");
        User x = saveUser("x");
        Map xMap = saveMap("x의 지도", x);
        ok(block(me, x));
        sync();
        // 차단 뒤에는 API로 만들 수 없는 기록(차단 직전 경합 등)을 직접 넣는다
        MapInvitation pending = mapInvitationRepository.save(MapInvitation.builder()
                .map(mapRepository.getReferenceById(xMap.getId()))
                .sender(userRepository.getReferenceById(x.getId()))
                .receiver(userRepository.getReferenceById(me.getId()))
                .status(InvitationStatus.PENDING)
                .build());
        sync();

        ok(perform(get("/api/map/" + pending.getId() + "/accept"), me))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));
        sync();

        assertThat(mapParticipationRepository.existsByMapIdAndUserId(xMap.getId(), me.getId())).isFalse();
        assertThat(statusOf(pending.getId())).isEqualTo(InvitationStatus.PENDING);
    }

    @Test
    @DisplayName("나를 차단하지 않은 사람의 초대 수락은 그대로 성공한다(차단한 사람을 내가 초대한 경우 포함)")
    void 차단한_쪽이_보낸_초대를_차단당한_쪽이_수락하면_성공() throws Exception {
        User me = saveUser("me");
        User blocked = saveUser("blocked");
        Map myMap = saveMap("내 지도", me);
        ok(block(me, blocked));
        sync();
        Long invitationId = inviteOk(me, myMap, blocked);

        ok(perform(get("/api/map/" + invitationId + "/accept"), blocked))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(myMap.getId(), blocked.getId())).isTrue();
    }

    // ===== 4. 초대 링크 참여 (#201) =====

    @Test
    @DisplayName("지도 소유자가 나를 차단했으면 초대 링크 참여는 MAP_INVITE_LINK400-4(강퇴와 같은 코드)이고 참여되지 않는다")
    void 나를_차단한_소유자_지도_링크_참여_MAP_INVITE_LINK400_4() throws Exception {
        User owner = saveUser("owner");
        User joiner = saveUser("joiner");
        Map map = saveMap("링크 지도", owner);
        String token = createLink(owner, map);
        ok(block(owner, joiner));
        sync();

        ok(perform(post("/api/map/invite-links/" + token + "/join"), joiner))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-4"));
        sync();

        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), joiner.getId())).isFalse();
    }

    @Test
    @DisplayName("반대 방향(내가 소유자를 차단)이면 초대 링크 참여는 그대로 성공한다")
    void 내가_소유자를_차단해도_링크_참여_성공() throws Exception {
        User owner = saveUser("owner");
        User joiner = saveUser("joiner");
        Map map = saveMap("링크 지도", owner);
        String token = createLink(owner, map);
        ok(block(joiner, owner));
        sync();

        ok(perform(post("/api/map/invite-links/" + token + "/join"), joiner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()));
        sync();

        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), joiner.getId())).isTrue();
    }

    // ---- helpers ----

    private ResultActions block(User blocker, User target) throws Exception {
        return ok(perform(post(BLOCKS + "/" + target.getId()), blocker));
    }

    private ResultActions unblock(User blocker, User target) throws Exception {
        return ok(perform(delete(BLOCKS + "/" + target.getId()), blocker));
    }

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
        return ok(perform(post("/api/map/" + map.getId() + "/share"), requester));
    }

    private ResultActions invite(User owner, Map map, List<Long> userIds) throws Exception {
        return ok(perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", userIds))), owner));
    }

    private Long inviteOk(User owner, Map map, User invitee) throws Exception {
        String body = invite(owner, map, List.of(invitee.getId()))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        sync();
        JsonNode node = objectMapper.readTree(body);
        return node.path("result").path("invitations").get(0).path("mapInvitationId").asLong();
    }

    private String createLink(User owner, Map map) throws Exception {
        String body = ok(perform(post("/api/map/" + map.getId() + "/invite-link"), owner))
                .andExpect(jsonPath("$.result.active").value(true))
                .andReturn().getResponse().getContentAsString();
        sync();
        return objectMapper.readTree(body).at("/result/token").asText();
    }

    private InvitationStatus statusOf(Long invitationId) {
        return mapInvitationRepository.findById(invitationId).orElseThrow().getStatus();
    }

    private void setBlockedAt(User blocker, User blocked, LocalDateTime createdAt) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE user_block SET created_at = :t WHERE blocker_id = :blocker AND blocked_id = :blocked")
                .setParameter("t", createdAt)
                .setParameter("blocker", blocker.getId())
                .setParameter("blocked", blocked.getId())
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
