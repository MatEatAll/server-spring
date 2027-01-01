package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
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
import org.springframework.http.MediaType;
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
import static org.assertj.core.api.Assertions.within;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #201 링크로 지도 초대: 실제 Security 필터·DB(H2)로 만들기·지금 링크·끄기·정보 조회(토큰 없이)·참여와
 * 강퇴 기록(강퇴·수락 흐름), 지도 삭제 때 외래 키 cascade를 확인한다.
 * 정보 조회는 Security 설정을 바꾸지 않고 /api/map/** 규칙(토큰 없음 통과)에 기대므로, 토큰 없이 성공하는 테스트로 그 동작을 고정한다.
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
@DisplayName("지도 초대 링크 API (#201)")
class MapInviteLinkApiTest {

    private static final String TOKEN_PATTERN = "[A-Za-z0-9_-]{43}";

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

    // ===== 정보 조회: 로그인 없이 (작성자 추가 요청 3, 완료 기준 2) =====

    @Test
    @DisplayName("토큰 없이 링크 정보 조회 성공: 지도 이름·설명·소유자 닉네임·프로필·마커 수·멤버 수·만료 시각, 지도 번호·사진 주소는 없다")
    void 토큰_없이_링크_정보_조회_성공() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        saveMarker(map, owner, "가게1", false);
        saveMarker(map, owner, "가게2", false);
        saveMarker(map, owner, "지운 가게", true);
        String token = createLink(owner, map);

        mockMvc.perform(get("/api/map/invite-links/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.mapTitle").value("성수 맛집"))
                .andExpect(jsonPath("$.result.mapDescription").value("설명"))
                .andExpect(jsonPath("$.result.ownerNickname").value(owner.getNickname()))
                .andExpect(jsonPath("$.result.ownerProfileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.ownerProfileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.markerCount").value(2))
                .andExpect(jsonPath("$.result.participantCount").value(2))
                .andExpect(jsonPath("$.result.expiresAt").isNotEmpty())
                .andExpect(jsonPath("$.result.mapId").doesNotExist())
                .andExpect(jsonPath("$.result.thumbnailUrl").doesNotExist())
                .andExpect(jsonPath("$.result.ownerId").doesNotExist())
                .andExpect(jsonPath("$.result.members").doesNotExist())
                .andExpect(jsonPath("$.result.defaultAuthority").doesNotExist())
                .andExpect(jsonPath("$.result.token").doesNotExist());
    }

    @Test
    @DisplayName("로그인한 사람이 불러도 정보 조회 응답은 같다(지도 번호 없음)")
    void 로그인해도_같은_정보() throws Exception {
        User owner = saveUser("owner");
        User guest = saveUser("guest");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);

        perform(get("/api/map/invite-links/" + token), guest)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.mapTitle").value("성수 맛집"))
                .andExpect(jsonPath("$.result.mapId").doesNotExist());
    }

    @Test
    @DisplayName("없는·만료된 링크 정보 조회는 각각 MAP_INVITE_LINK400-1·400-2이고 result 키가 없다")
    void 없음_만료_정보_조회는_result_없음() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);

        mockMvc.perform(get("/api/map/invite-links/" + "x".repeat(43)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-1"))
                .andExpect(jsonPath("$.result").doesNotExist());

        expireLink(token);
        mockMvc.perform(get("/api/map/invite-links/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-2"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    @Test
    @DisplayName("토큰 자리에 형식이 잘못된 로그인 토큰을 붙이면 /api/map/** 규칙대로 401 TOKEN401-3 (알려진 동작)")
    void 잘못된_로그인_토큰_정보_조회는_401() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);

        mockMvc.perform(get("/api/map/invite-links/" + token).header("Authorization", "Bearer abc.def.ghi"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("TOKEN401-3"));
    }

    // ===== 만들기·지금 링크·끄기 (완료 기준 1·5, 작성자 추가 요청 1·2) =====

    @Test
    @DisplayName("소유자가 만들면 43자 토큰·inviteUrl·7일 뒤 만료, 다시 만들면 같은 링크, 지금 링크 조회도 같은 링크")
    void 만들기_재사용_지금_링크() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);

        JsonNode first = result(ok(perform(post(linkPath(map)), owner)).andExpect(jsonPath("$.result.active").value(true)));
        String token = first.path("token").asText();
        assertThat(token).matches(TOKEN_PATTERN);
        assertThat(token).doesNotContain(String.valueOf(map.getId()));
        assertThat(first.path("inviteUrl").asText()).isEqualTo("https://mateatall.com/invite/" + token);
        LocalDateTime expiresAt = LocalDateTime.parse(first.path("expiresAt").asText());
        assertThat(expiresAt).isCloseTo(LocalDateTime.now().plusDays(7), within(1, ChronoUnit.MINUTES));
        sync();

        JsonNode second = result(ok(perform(post(linkPath(map)), owner)));
        assertThat(second.path("token").asText()).isEqualTo(token);
        assertThat(second.path("expiresAt").asText()).isEqualTo(first.path("expiresAt").asText());

        ok(perform(get(linkPath(map)), owner))
                .andExpect(jsonPath("$.result.active").value(true))
                .andExpect(jsonPath("$.result.token").value(token))
                .andExpect(jsonPath("$.result.inviteUrl").value("https://mateatall.com/invite/" + token))
                .andExpect(jsonPath("$.result.expiresAt").value(first.path("expiresAt").asText()));
        assertThat(countLinks(map)).isEqualTo(1);
    }

    @Test
    @DisplayName("소유자가 링크를 끄면 지금 링크는 active=false, 그 링크로 조회·참여는 MAP_INVITE_LINK400-3, 다시 만들면 새 토큰")
    void 끄면_조회_참여_안_되고_다시_만들면_새_링크() throws Exception {
        User owner = saveUser("owner");
        User guest = saveUser("guest");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);

        ok(perform(delete(linkPath(map)), owner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.active").value(false));
        sync();

        ok(perform(get(linkPath(map)), owner))
                .andExpect(jsonPath("$.result.active").value(false))
                .andExpect(jsonPath("$.result.token").isEmpty())
                .andExpect(jsonPath("$.result.inviteUrl").isEmpty())
                .andExpect(jsonPath("$.result.expiresAt").isEmpty());
        mockMvc.perform(get("/api/map/invite-links/" + token))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-3"))
                .andExpect(jsonPath("$.result").doesNotExist());
        ok(perform(post("/api/map/invite-links/" + token + "/join"), guest))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-3"))
                .andExpect(jsonPath("$.result").doesNotExist());
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), guest.getId())).isFalse();

        // 링크가 없어도 끄기는 성공
        ok(perform(delete(linkPath(map)), owner)).andExpect(jsonPath("$.isSuccess").value(true));

        String newToken = createLink(owner, map);
        assertThat(newToken).isNotEqualTo(token);
        mockMvc.perform(get("/api/map/invite-links/" + newToken)).andExpect(jsonPath("$.isSuccess").value(true));
    }

    @Test
    @DisplayName("만료된 뒤 만들면 새 토큰이다")
    void 만료_뒤_만들면_새_링크() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);
        expireLink(token);

        ok(perform(get(linkPath(map)), owner)).andExpect(jsonPath("$.result.active").value(false));
        assertThat(createLink(owner, map)).isNotEqualTo(token);
    }

    @Test
    @DisplayName("멤버(소유자 아님)는 만들기·지금 링크·끄기 모두 MAP400-3, 비참여자는 MAP_PARTICIPANT400-1, 없는 지도는 MAP400-1")
    void 소유자만_링크_관리() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        User outsider = saveUser("outsider");
        Map map = saveMap("성수 맛집", owner, MapAuthority.ALL);
        addMember(map, member);

        ok(perform(post(linkPath(map)), member)).andExpect(jsonPath("$.code").value("MAP400-3"));
        ok(perform(get(linkPath(map)), member)).andExpect(jsonPath("$.code").value("MAP400-3"));
        ok(perform(delete(linkPath(map)), member)).andExpect(jsonPath("$.code").value("MAP400-3"));
        ok(perform(post(linkPath(map)), outsider)).andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-1"));
        ok(perform(post("/api/map/999999999/invite-link"), owner)).andExpect(jsonPath("$.code").value("MAP400-1"));
        assertThat(countLinks(map)).isZero();

        mockMvc.perform(post(linkPath(map)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
    }

    // ===== 참여 (완료 기준 3·4, 작성자 추가 요청 4·5) =====

    @Test
    @DisplayName("로그인한 사람이 링크로 참여하면 지도 기본 권한(EDIT)의 MEMBER가 되고 내 지도 목록에 나온다")
    void 링크로_참여하면_기본_권한_멤버() throws Exception {
        User owner = saveUser("owner");
        User guest = saveUser("guest");
        Map map = saveMap("성수 맛집", owner, MapAuthority.EDIT);
        String token = createLink(owner, map);

        ok(perform(post("/api/map/invite-links/" + token + "/join"), guest))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.authority").value("EDIT"));
        sync();

        MapParticipation joined = mapParticipationRepository.findByMapIdAndUserId(map.getId(), guest.getId()).orElseThrow();
        assertThat(joined.getRole()).isEqualTo(MapRole.MEMBER);
        assertThat(joined.getAuthority()).isEqualTo(MapAuthority.EDIT);
        ok(perform(get("/api/map"), guest))
                .andExpect(jsonPath("$.result.maps", hasSize(1)))
                .andExpect(jsonPath("$.result.maps[0].mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.maps[0].myAuthority").value("EDIT"));
        // 링크는 여러 사람이 쓸 수 있다
        mockMvc.perform(get("/api/map/invite-links/" + token)).andExpect(jsonPath("$.result.participantCount").value(2));
    }

    @Test
    @DisplayName("이미 멤버(소유자 포함)면 MAP_PARTICIPANT400-2와 result.mapId, 참여 행은 늘지 않는다")
    void 이미_멤버면_400_2와_mapId() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        String token = createLink(owner, map);

        ok(perform(post("/api/map/invite-links/" + token + "/join"), member))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-2"))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()));
        ok(perform(post("/api/map/invite-links/" + token + "/join"), owner))
                .andExpect(jsonPath("$.code").value("MAP_PARTICIPANT400-2"))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()));
        sync();
        assertThat(mapParticipationRepository.findAllByMapId(map.getId())).hasSize(2);
    }

    @Test
    @DisplayName("만료된 링크로는 멤버여도 지도 번호를 받지 못한다(링크 상태를 먼저 본다)")
    void 만료_링크는_멤버에게도_mapId_없음() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        String token = createLink(owner, map);
        expireLink(token);

        ok(perform(post("/api/map/invite-links/" + token + "/join"), member))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-2"))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    @Test
    @DisplayName("토큰 없이 참여하면 401 USER400-4, 없는 링크로 참여하면 MAP_INVITE_LINK400-1")
    void 비로그인_참여_401_없는_링크_400_1() throws Exception {
        User owner = saveUser("owner");
        User guest = saveUser("guest");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        String token = createLink(owner, map);

        mockMvc.perform(post("/api/map/invite-links/" + token + "/join"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
        ok(perform(post("/api/map/invite-links/nope/join"), guest))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-1"));
    }

    @Test
    @DisplayName("강퇴된 사람은 링크로 참여할 수 없다(MAP_INVITE_LINK400-4)")
    void 강퇴된_사람은_링크_참여_불가() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        String token = createLink(owner, map);

        kick(owner, map, member);
        assertThat(countBans(map, member)).isOne();

        ok(perform(post("/api/map/invite-links/" + token + "/join"), member))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-4"))
                .andExpect(jsonPath("$.result").doesNotExist());
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), member.getId())).isFalse();
        // 정보 조회는 누군지 모르므로 그대로 된다
        mockMvc.perform(get("/api/map/invite-links/" + token)).andExpect(jsonPath("$.isSuccess").value(true));
    }

    @Test
    @DisplayName("강퇴된 사람이 참여 요청을 보냈다가 취소해도 링크로는 참여할 수 없다")
    void 강퇴자가_참여요청_보냈다_취소해도_불가() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        String token = createLink(owner, map);
        kick(owner, map, member);

        ok(perform(post("/api/map/" + map.getId() + "/share"), member)).andExpect(jsonPath("$.isSuccess").value(true));
        ok(perform(delete("/api/map/" + map.getId() + "/share"), member)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        ok(perform(post("/api/map/invite-links/" + token + "/join"), member))
                .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-4"));
    }

    @Test
    @DisplayName("강퇴된 사람도 소유자 직접 초대를 수락하면 다시 멤버가 되고 강퇴 기록이 지워진다")
    void 강퇴_뒤_소유자_초대_수락하면_기록_삭제() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        Long firstInvitationId = inviteOk(owner, map, member);
        acceptOk(member, firstInvitationId);
        kick(owner, map, member);
        assertThat(countBans(map, member)).isOne();

        Long invitationId = inviteOk(owner, map, member);
        acceptOk(member, invitationId);

        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), member.getId())).isTrue();
        assertThat(countBans(map, member)).isZero();
    }

    @Test
    @DisplayName("강퇴된 사람의 참여 요청을 소유자가 수락해도 강퇴 기록이 지워진다")
    void 강퇴_뒤_참여요청_수락하면_기록_삭제() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        kick(owner, map, member);

        ok(perform(post("/api/map/" + map.getId() + "/share"), member)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        Long requestId = mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), member.getId(), owner.getId())
                .orElseThrow().getId();
        acceptOk(owner, requestId);

        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), member.getId())).isTrue();
        assertThat(countBans(map, member)).isZero();
    }

    @Test
    @DisplayName("다른 지도의 강퇴 기록은 이 지도 링크 참여를 막지 않는다")
    void 다른_지도_강퇴는_상관없음() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map kickedFrom = saveMap("다른 지도", owner, MapAuthority.READ);
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(kickedFrom, member);
        kick(owner, kickedFrom, member);
        String token = createLink(owner, map);

        ok(perform(post("/api/map/invite-links/" + token + "/join"), member))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()));
    }

    @Test
    @DisplayName("링크로 참여하면 대기 중이던 초대가 닫혀 받은 초대 목록에서 빠지고, 참여 요청도 닫힌다")
    void 링크_참여하면_대기_초대_요청_닫힘() throws Exception {
        User owner = saveUser("owner");
        User invited = saveUser("invited");
        User requester = saveUser("requester");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        Long invitationId = inviteOk(owner, map, invited);
        ok(perform(post("/api/map/" + map.getId() + "/share"), requester)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        String token = createLink(owner, map);

        ok(perform(post("/api/map/invite-links/" + token + "/join"), invited)).andExpect(jsonPath("$.isSuccess").value(true));
        ok(perform(post("/api/map/invite-links/" + token + "/join"), requester)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        assertThat(mapInvitationRepository.findById(invitationId).orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        assertThat(mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(map.getId(), requester.getId(), owner.getId())
                .orElseThrow().getStatus()).isEqualTo(InvitationStatus.ACCEPTED);
        ok(perform(get("/api/map/invitations/received"), invited)).andExpect(jsonPath("$.result.invitations", hasSize(0)));
        ok(perform(get("/api/map/join-requests/received"), owner)).andExpect(jsonPath("$.result.joinRequests", hasSize(0)));
    }

    // ===== 경로·삭제 =====

    @Test
    @DisplayName("/invite-links/{token} 경로는 /{id}/accept·/{id}/reject·/{id}/members 경로와 겹치지 않는다")
    void 경로_겹침_없음() throws Exception {
        for (String word : List.of("accept", "reject", "members")) {
            // 토큰 없이 부른다: 수락·거절·멤버 조회로 갔다면 로그인 필요(401 USER400-4)가 나왔을 것
            mockMvc.perform(get("/api/map/invite-links/" + word))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-1"));
        }
    }

    @Test
    @DisplayName("지도를 삭제하면 그 지도의 초대 링크와 강퇴 기록도 지워지고 삭제는 성공한다(외래 키 ON DELETE CASCADE)")
    void 지도_삭제하면_링크와_강퇴기록도_삭제() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("성수 맛집", owner, MapAuthority.READ);
        addMember(map, member);
        String token = createLink(owner, map);
        kick(owner, map, member);
        assertThat(countLinks(map)).isOne();

        ok(perform(delete("/api/map/" + map.getId()), owner)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        assertThat(count("SELECT COUNT(*) FROM map WHERE id = " + map.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_invite_link WHERE map_id = " + map.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_member_ban WHERE map_id = " + map.getId())).isZero();
        mockMvc.perform(get("/api/map/invite-links/" + token)).andExpect(jsonPath("$.code").value("MAP_INVITE_LINK400-1"));
    }

    // ---- helpers ----

    private String linkPath(Map map) {
        return "/api/map/" + map.getId() + "/invite-link";
    }

    private String createLink(User owner, Map map) throws Exception {
        JsonNode result = result(ok(perform(post(linkPath(map)), owner)).andExpect(jsonPath("$.isSuccess").value(true)));
        sync();
        return result.path("token").asText();
    }

    private JsonNode result(ResultActions actions) throws Exception {
        return objectMapper.readTree(actions.andReturn().getResponse().getContentAsString()).path("result");
    }

    private void expireLink(String token) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE map_invite_link SET expires_at = :t WHERE token = :token")
                .setParameter("t", LocalDateTime.now().minusMinutes(1))
                .setParameter("token", token)
                .executeUpdate();
        entityManager.clear();
    }

    private Long inviteOk(User owner, Map map, User invitee) throws Exception {
        String body = ok(perform(post("/api/map/" + map.getId() + "/invitation")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(invitee.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        sync();
        return objectMapper.readTree(body).path("result").path("invitations").get(0).path("mapInvitationId").asLong();
    }

    private void acceptOk(User user, Long invitationId) throws Exception {
        ok(perform(get("/api/map/" + invitationId + "/accept"), user)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();
    }

    private void kick(User owner, Map map, User member) throws Exception {
        ok(perform(delete("/api/map/" + map.getId() + "/members")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(java.util.Map.of("userIds", List.of(member.getId())))), owner))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        assertThat(mapParticipationRepository.existsByMapIdAndUserId(map.getId(), member.getId())).isFalse();
    }

    private long countLinks(Map map) {
        return count("SELECT COUNT(*) FROM map_invite_link WHERE map_id = " + map.getId());
    }

    private long countBans(Map map, User user) {
        return count("SELECT COUNT(*) FROM map_member_ban WHERE map_id = " + map.getId() + " AND user_id = " + user.getId());
    }

    private long count(String sql) {
        entityManager.flush();
        return ((Number) entityManager.createNativeQuery(sql).getSingleResult()).longValue();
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

    private Map saveMap(String title, User owner, MapAuthority defaultAuthority) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(defaultAuthority)
                .discoverable(true) // #221: 참여 요청은 찾기를 켠 지도에만 보낼 수 있다
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        sync();
        return saved;
    }

    private void addMember(Map map, User member) {
        mapParticipationRepository.save(MapParticipation.builder()
                .map(mapRepository.getReferenceById(map.getId())).user(member)
                .role(MapRole.MEMBER).authority(MapAuthority.READ).build());
        sync();
    }

    private void saveMarker(Map map, User owner, String name, boolean deleted) {
        Marker marker = Marker.builder()
                .map(mapRepository.getReferenceById(map.getId()))
                .user(userRepository.getReferenceById(owner.getId()))
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress("서울 성동구 " + name)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        if (deleted) {
            marker.softDelete();
        }
        entityManager.persist(marker);
        sync();
    }
}
