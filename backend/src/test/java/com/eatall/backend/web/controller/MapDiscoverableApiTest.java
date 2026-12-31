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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #221 지도 찾기 허용 설정(map.discoverable): 처음 값 꺼짐, 켜고 끄기 PATCH /api/map/{mapId}/discoverable(소유자만),
 * 내 지도 목록의 discoverable, 남의 지도 목록·소유자 찾기는 켠 지도만, 꺼진 지도에 새 참여 요청은 MAP_INVITATION400-7,
 * 이미 들어온 요청은 그대로. 실제 DB(H2)로 확인한다.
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
@DisplayName("지도 찾기 허용 설정 API (#221)")
class MapDiscoverableApiTest {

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

    // ===== 처음 값 =====

    @Test
    @DisplayName("지도 만들기 API로 만든 새 지도는 찾기 허용이 꺼져 있고 내 지도 목록에도 discoverable false로 나온다")
    void 새_지도는_처음_값_꺼짐() throws Exception {
        User owner = saveUser("owner");

        String body = ok(perform(post("/api/map")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of(
                        "title", "새 지도", "description", "설명", "defaultAuthority", "READ"))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        Long mapId = objectMapper.readTree(body).at("/result/mapId").asLong();
        sync();

        assertThat(mapRepository.findById(mapId).orElseThrow().isDiscoverable()).isFalse();
        ok(perform(get("/api/map"), owner))
                .andExpect(jsonPath(item(mapId) + ".discoverable", contains(false)));
    }

    @Test
    @DisplayName("값을 따로 주지 않고 저장한 지도(기존 지도와 같은 경우)는 찾기 허용이 꺼져 있다")
    void 값_없이_저장한_지도는_꺼짐() {
        User owner = saveUser("owner");
        Map map = saveMap("기존 지도", owner, false);

        assertThat(mapRepository.findById(map.getId()).orElseThrow().isDiscoverable()).isFalse();
        Object stored = entityManager.createNativeQuery("SELECT discoverable FROM map WHERE id = :id")
                .setParameter("id", map.getId())
                .getSingleResult();
        assertThat(stored).isEqualTo(false);
    }

    @Test
    @DisplayName("칸 값을 주지 않은 INSERT(옛 코드·직접 넣은 행)는 DB 기본값으로 꺼짐이 된다")
    void 칸_없이_INSERT하면_DB_기본값_꺼짐() {
        entityManager.flush();
        entityManager.createNativeQuery(
                        "INSERT INTO map (title, description, default_authority) VALUES ('옛 코드 지도', '설명', 'READ')")
                .executeUpdate();
        Object stored = entityManager.createNativeQuery("SELECT discoverable FROM map WHERE title = '옛 코드 지도'")
                .getSingleResult();
        assertThat(stored).isEqualTo(false);
    }

    // ===== 켜고 끄기 =====

    @Test
    @DisplayName("소유자는 켜고 끌 수 있고 같은 값으로 다시 보내도 성공한다. 응답은 mapId·discoverable")
    void 소유자_켜기_끄기_멱등() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner, false);

        setDiscoverable(owner, map, true)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.discoverable").value(true));
        sync();
        assertThat(mapRepository.findById(map.getId()).orElseThrow().isDiscoverable()).isTrue();

        setDiscoverable(owner, map, true)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.discoverable").value(true));

        setDiscoverable(owner, map, false)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.discoverable").value(false));
        sync();
        assertThat(mapRepository.findById(map.getId()).orElseThrow().isDiscoverable()).isFalse();
    }

    @Test
    @DisplayName("ALL 권한 멤버는 MAP400-3, 참여하지 않은 사람은 MAP_PARTICIPANT400-1, 없는 지도는 MAP400-1로 거절되고 값은 그대로다")
    void 소유자가_아니면_거절() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        User stranger = saveUser("stranger");
        Map map = saveMap("내 지도", owner, false);
        addMember(map, member, MapAuthority.ALL);

        setDiscoverable(member, map, true)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-3"));
        setDiscoverable(stranger, map, true)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-1"));
        ok(perform(patch("/api/map/999999999/discoverable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"discoverable\":true}"), owner))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-1"));
        sync();

        assertThat(mapRepository.findById(map.getId()).orElseThrow().isDiscoverable()).isFalse();
    }

    @Test
    @DisplayName("discoverable 값이 없으면 VALIDATION400-1")
    void 값이_없으면_VALIDATION400_1() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner, false);

        ok(perform(patch("/api/map/" + map.getId() + "/discoverable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"), owner))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-1"));
    }

    @Test
    @DisplayName("토큰 없이 켜면 HTTP 401 USER400-4")
    void 토큰_없이_켜면_401() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner, false);

        mockMvc.perform(patch("/api/map/" + map.getId() + "/discoverable")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"discoverable\":true}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
    }

    // ===== 내 지도 목록 =====

    @Test
    @DisplayName("내 지도 목록(GET /api/map)의 지도마다 현재 discoverable 값이 내려간다 (소유자·멤버 모두)")
    void 내_지도_목록에_discoverable() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map on = saveMap("켠 지도", owner, true);
        Map off = saveMap("끈 지도", owner, false);
        addMember(on, member, MapAuthority.READ);
        addMember(off, member, MapAuthority.READ);

        for (User who : List.of(owner, member)) {
            ok(perform(get("/api/map"), who))
                    .andExpect(jsonPath("$.result.maps", hasSize(2)))
                    .andExpect(jsonPath("$.result.maps[*]", everyItem(hasKey("discoverable"))))
                    .andExpect(jsonPath(item(on.getId()) + ".discoverable", contains(true)))
                    .andExpect(jsonPath(item(off.getId()) + ".discoverable", contains(false)))
                    // 기존 필드 유지
                    .andExpect(jsonPath(item(on.getId()) + ".description", contains("설명")));
        }
    }

    // ===== 남의 지도 목록 =====

    @Test
    @DisplayName("남의 지도 목록에는 켠 지도만 나오고(본인 조회도 같음) description 키는 있고 null, thumbnailUrl은 사진 주소다")
    void 남의_지도_목록은_켠_지도만() throws Exception {
        User owner = saveUser("owner");
        User viewer = saveUser("viewer");
        Map on = saveMap("켠 지도", owner, true);
        Map off = saveMap("끈 지도", owner, false);
        setThumbnail(on, "/api/reviews/images/map_on.jpg");
        setThumbnail(off, "/api/reviews/images/map_off.jpg");

        for (User who : List.of(viewer, owner)) {
            String body = ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), who))
                    .andExpect(jsonPath("$.isSuccess").value(true))
                    .andExpect(jsonPath("$.result.maps", hasSize(1)))
                    .andExpect(jsonPath("$.result.maps[0].mapId").value(on.getId()))
                    .andExpect(jsonPath("$.result.maps[0].title").value("켠 지도"))
                    .andExpect(jsonPath("$.result.maps[0]", hasKey("description")))
                    .andExpect(jsonPath("$.result.maps[0].description").value(nullValue()))
                    .andExpect(jsonPath("$.result.maps[0].thumbnailUrl").value("/api/reviews/images/map_on.jpg"))
                    .andExpect(jsonPath("$.result.maps[0].markerCount").value(0))
                    .andExpect(jsonPath("$.result.maps[0].participantCount").value(1))
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain("map_off").contains("\"description\":null");
        }
    }

    @Test
    @DisplayName("켠 지도가 없으면 남의 지도 목록은 소유자 정보 + 빈 목록이고, 다시 끄면 목록에서 빠진다")
    void 켠_지도가_없으면_빈_목록() throws Exception {
        User owner = saveUser("owner");
        User viewer = saveUser("viewer");
        Map map = saveMap("지도", owner, false);

        ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), viewer))
                .andExpect(jsonPath("$.result.ownerId").value(owner.getId()))
                .andExpect(jsonPath("$.result.nickname").value(owner.getNickname()))
                .andExpect(jsonPath("$.result.maps", hasSize(0)));

        setDiscoverable(owner, map, true).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), viewer))
                .andExpect(jsonPath("$.result.maps", hasSize(1)));

        setDiscoverable(owner, map, false).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        ok(perform(get("/api/map/owners/" + owner.getId() + "/maps"), viewer))
                .andExpect(jsonPath("$.result.maps", hasSize(0)));
    }

    // ===== 소유자 찾기 =====

    @Test
    @DisplayName("소유자 찾기에는 켠 지도를 소유한 사람만 나온다 (꺼진 지도만 가진 소유자·멤버로만 참여한 사람은 안 나옴)")
    void 소유자_찾기는_켠_지도_소유자만() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        User viewer = saveUser("viewer");
        Map map = saveMap("지도", owner, false);
        Map otherOn = saveMap("남의 켠 지도", saveUser("other"), true);
        addMember(otherOn, member, MapAuthority.READ);

        search(viewer, owner.getNickname()).andExpect(jsonPath("$.result.owners", hasSize(0)));
        search(viewer, member.getNickname()).andExpect(jsonPath("$.result.owners", hasSize(0)));

        setDiscoverable(owner, map, true).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        search(viewer, owner.getNickname())
                .andExpect(jsonPath("$.result.owners", hasSize(1)))
                .andExpect(jsonPath("$.result.owners[0].userId").value(owner.getId()))
                .andExpect(jsonPath("$.result.owners[0].nickname").value(owner.getNickname()));
    }

    // ===== 참여 요청 =====

    @Test
    @DisplayName("꺼진 지도에 참여 요청하면 MAP_INVITATION400-7이고 요청이 저장되지 않으며 알림도 없다")
    void 꺼진_지도_참여요청은_MAP_INVITATION400_7() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("끈 지도", owner, false);

        share(requester, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-7"))
                .andExpect(jsonPath("$.message").value("참여 요청을 받지 않는 지도입니다."));
        sync();

        assertThat(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), requester.getId(), owner.getId())).isEmpty();
        verify(fcmService, never()).sendToUser(eq(NotificationType.MAP_JOIN_REQUEST), any(), anyString(), anyString(), any(), any());
    }

    @Test
    @DisplayName("켰을 때 들어온 대기 요청은 끈 뒤에도 받은 요청 목록에 남고 소유자가 수락할 수 있다")
    void 끄기_전_대기요청은_유지되고_수락_가능() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map map = saveMap("지도", owner, true);
        Long requestId = requestOk(requester, map);

        setDiscoverable(owner, map, false).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        ok(perform(get("/api/map/join-requests/received"), owner))
                .andExpect(jsonPath("$.result.joinRequests", hasSize(1)))
                .andExpect(jsonPath("$.result.joinRequests[0].mapInvitationId").value(requestId));
        ok(perform(get("/api/map/" + requestId + "/accept"), owner))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), requester.getId())).isTrue();
    }

    @Test
    @DisplayName("끈 지도의 대기 요청은 거절할 수 있고, 요청자는 다시 보내면 400-7이지만 취소는 할 수 있다")
    void 끈_지도의_대기요청_거절_취소_가능_재요청은_400_7() throws Exception {
        User owner = saveUser("owner");
        User rejected = saveUser("rejected");
        User canceler = saveUser("canceler");
        Map map = saveMap("지도", owner, true);
        Long rejectedId = requestOk(rejected, map);
        Long cancelId = requestOk(canceler, map);

        setDiscoverable(owner, map, false).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        ok(perform(get("/api/map/" + rejectedId + "/reject"), owner)).andExpect(jsonPath("$.isSuccess").value(true));

        share(canceler, map)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITATION400-7"));
        sync();
        assertThat(mapInvitationRepository.findById(cancelId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.PENDING);

        ok(perform(delete("/api/map/" + map.getId() + "/share"), canceler)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapInvitationRepository.findById(cancelId)).isEmpty();
        assertThat(mapInvitationRepository.findById(rejectedId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.DECLINED);
    }

    @Test
    @DisplayName("소유자가 나를 차단했을 때: 켠 지도는 지금처럼 MAP_INVITATION400-6, 꺼진 지도는 MAP_INVITATION400-7")
    void 차단과_꺼짐_순서() throws Exception {
        User owner = saveUser("owner");
        User requester = saveUser("requester");
        Map on = saveMap("켠 지도", owner, true);
        Map off = saveMap("끈 지도", owner, false);
        ok(perform(post("/api/user/blocks/" + requester.getId()), owner)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        share(requester, on).andExpect(jsonPath("$.code").value("MAP_INVITATION400-6"));
        share(requester, off).andExpect(jsonPath("$.code").value("MAP_INVITATION400-7"));
    }

    @Test
    @DisplayName("꺼진 지도라도 소유자 본인 요청은 MAP_INVITATION400-4, 이미 멤버는 MAP_PARTICIPANT400-2로 지금과 같다")
    void 꺼진_지도_소유자_멤버는_기존_코드() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("끈 지도", owner, false);
        addMember(map, member, MapAuthority.READ);

        share(owner, map).andExpect(jsonPath("$.code").value("MAP_INVITATION400-4"));
        share(member, map).andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-2"));
    }

    @Test
    @DisplayName("꺼진 지도도 소유자의 직접 초대는 지금처럼 된다")
    void 꺼진_지도도_직접_초대는_가능() throws Exception {
        User owner = saveUser("owner");
        User invitee = saveUser("invitee");
        Map map = saveMap("끈 지도", owner, false);

        ok(perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    // ---- helpers ----

    private ResultActions setDiscoverable(User user, Map map, boolean value) throws Exception {
        return ok(perform(patch("/api/map/" + map.getId() + "/discoverable")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"discoverable\":" + value + "}"), user));
    }

    private ResultActions search(User viewer, String nickname) throws Exception {
        return ok(perform(get("/api/map/search").param("nickname", nickname), viewer))
                .andExpect(jsonPath("$.isSuccess").value(true));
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

    private String item(Long mapId) {
        return "$.result.maps[?(@.mapId == " + mapId + ")]";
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

    private Map saveMap(String title, User owner, boolean discoverable) {
        Map.MapBuilder builder = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ);
        if (discoverable) {
            builder.discoverable(true);
        }
        Map map = builder.build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        sync();
        return saved;
    }

    private void addMember(Map map, User member, MapAuthority authority) {
        mapParticipationRepository.save(MapParticipation.builder()
                .map(mapRepository.getReferenceById(map.getId())).user(member)
                .role(MapRole.MEMBER).authority(authority).build());
        sync();
    }

    private void setThumbnail(Map map, String url) {
        mapRepository.findById(map.getId()).orElseThrow().updateThumbnailUrl(url);
        sync();
    }
}
