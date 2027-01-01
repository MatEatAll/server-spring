package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #221 지도 소유자 찾기 GET /api/map/search?nickname= 닉네임 일부 일치.
 * 같은 닉네임 → 그 글자로 시작 → 나머지 순(같은 단계 안은 닉네임 순), 최대 20명, 나 제외, 찾기를 켠 지도가 있는 소유자만,
 * 빈 값·공백은 빈 목록, %·_·! 는 보통 글자. 실제 DB(H2)로 JPQL(LIKE ESCAPE·ORDER BY CASE·LIMIT)을 돌린다.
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
@DisplayName("지도 소유자 찾기 - 닉네임 일부 일치 (#221)")
class MapOwnerSearchApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private MapParticipationRepository mapParticipationRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("작성자 예시: '민트라떼'·'민트국수'가 있을 때 \"민트\"로 두 명, \"민트라떼\"로 '민트라떼'가 맨 위")
    void 민트라떼_민트국수_예시() throws Exception {
        User viewer = owner("조회자", false);
        owner("민트라떼", true);
        owner("민트국수", true);

        search(viewer, "민트")
                .andExpect(jsonPath("$.result.owners", hasSize(2)))
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("민트국수", "민트라떼")));
        search(viewer, "민트라떼")
                .andExpect(jsonPath("$.result.owners[0].nickname").value("민트라떼"));
    }

    @Test
    @DisplayName("같은 닉네임 → 그 글자로 시작 → 나머지 순이고, 같은 단계 안은 닉네임 순이다")
    void 같음_시작_나머지_순서() throws Exception {
        User viewer = owner("조회자", false);
        owner("아이스민트라떼", true);   // 나머지
        owner("민트라떼짱", true);       // 시작
        owner("가민트라떼", true);       // 나머지
        owner("민트라떼", true);         // 같음
        owner("민트라떼1", true);        // 시작

        search(viewer, "민트라떼")
                .andExpect(jsonPath("$.result.owners[*].nickname",
                        contains("민트라떼", "민트라떼1", "민트라떼짱", "가민트라떼", "아이스민트라떼")));
        // 가운데 일치("트라")는 나머지 단계
        search(viewer, "트라")
                .andExpect(jsonPath("$.result.owners", hasSize(5)));
    }

    @Test
    @DisplayName("맞는 사람이 21명이어도 20명까지만 준다(닉네임 순 앞 20명)")
    void 최대_20명() throws Exception {
        User viewer = owner("조회자", false);
        List<String> expected = new ArrayList<>();
        for (int i = 1; i <= 21; i++) {
            String name = String.format("스물%02d", i);
            owner(name, true);
            if (i <= 20) {
                expected.add(name);
            }
        }

        search(viewer, "스물")
                .andExpect(jsonPath("$.result.owners", hasSize(20)))
                .andExpect(jsonPath("$.result.owners[*].nickname", contains(expected.toArray())));
    }

    @Test
    @DisplayName("로그인해서 찾으면 나 자신은 빠지고, 토큰 없이 찾으면 200으로 모두 나온다")
    void 나_제외_비로그인_가능() throws Exception {
        User me = owner("민트나", true);
        owner("민트너", true);

        search(me, "민트")
                .andExpect(jsonPath("$.result.owners", hasSize(1)))
                .andExpect(jsonPath("$.result.owners[0].nickname").value("민트너"));

        mockMvc.perform(get("/api/map/search").param("nickname", "민트"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.owners", hasSize(2)));
    }

    @Test
    @DisplayName("켠 지도가 없는 소유자와 켠 지도에 멤버로만 참여한 사람은 나오지 않는다")
    void 켠_지도_없는_사람_제외() throws Exception {
        User viewer = owner("조회자", false);
        User on = owner("민트켬", true);
        owner("민트끔", false);
        User member = saveUser("민트멤버");
        Map otherOn = mapRepository.findDiscoverableMapsByOwnerLatestFirst(on.getId(), MapRole.OWNER).get(0);
        mapParticipationRepository.save(MapParticipation.builder()
                .map(otherOn).user(member).role(MapRole.MEMBER).authority(MapAuthority.READ).build());
        sync();

        search(viewer, "민트")
                .andExpect(jsonPath("$.result.owners", hasSize(1)))
                .andExpect(jsonPath("$.result.owners[0].nickname").value("민트켬"));
    }

    @Test
    @DisplayName("빈 값·공백만·파라미터 없음은 빈 목록이다 (오류 아님)")
    void 빈_값_공백_빈_목록() throws Exception {
        User viewer = owner("조회자", false);
        owner("민트", true);

        search(viewer, "").andExpect(jsonPath("$.result.owners", hasSize(0)));
        search(viewer, "   ").andExpect(jsonPath("$.result.owners", hasSize(0)));
        search(viewer, "　\t").andExpect(jsonPath("$.result.owners", hasSize(0)));
        ok(perform(get("/api/map/search"), viewer))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.owners", hasSize(0)));
    }

    @Test
    @DisplayName("결과가 없으면 빈 목록이다 (오류 아님)")
    void 결과_없음_빈_목록() throws Exception {
        User viewer = owner("조회자", false);

        search(viewer, "없는닉네임").andExpect(jsonPath("$.result.owners", hasSize(0)));
    }

    @Test
    @DisplayName("%, _, ! 는 보통 글자로 다룬다")
    void 특수문자는_보통_글자() throws Exception {
        User viewer = owner("조회자", false);
        owner("50%할인", true);
        owner("500원", true);
        owner("a_b", true);
        owner("axb", true);
        owner("와!맛", true);
        owner("와맛", true);

        search(viewer, "50%")
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("50%할인")));
        search(viewer, "%")
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("50%할인")));
        search(viewer, "_")
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("a_b")));
        search(viewer, "a_b")
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("a_b")));
        search(viewer, "!")
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("와!맛")));
        search(viewer, "!!")
                .andExpect(jsonPath("$.result.owners", hasSize(0)));
    }

    @Test
    @DisplayName("앞뒤 공백은 무시하고 찾는다")
    void 앞뒤_공백_무시() throws Exception {
        User viewer = owner("조회자", false);
        owner("민트라떼", true);

        search(viewer, "  민트라떼  ")
                .andExpect(jsonPath("$.result.owners", hasSize(1)))
                .andExpect(jsonPath("$.result.owners[0].nickname").value("민트라떼"));
    }

    @Test
    @DisplayName("차단 관계로는 거르지 않는다 (#204 결정 유지): 나를 차단한 소유자·내가 차단한 소유자 모두 나온다")
    void 차단_관계는_거르지_않음() throws Exception {
        User viewer = owner("조회자", false);
        User blocksMe = owner("민트차단함", true);
        User blockedByMe = owner("민트차단됨", true);
        ok(perform(post("/api/user/blocks/" + viewer.getId()), blocksMe)).andExpect(jsonPath("$.isSuccess").value(true));
        ok(perform(post("/api/user/blocks/" + blockedByMe.getId()), viewer)).andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        search(viewer, "민트차단")
                .andExpect(jsonPath("$.result.owners", hasSize(2)))
                .andExpect(jsonPath("$.result.owners[*].nickname", contains("민트차단됨", "민트차단함")))
                .andExpect(jsonPath("$.result.owners[*].nickname", not(hasItem("차단한 사용자"))));
    }

    @Test
    @DisplayName("응답 항목 모양은 그대로다: userId, nickname, profileImage")
    void 응답_모양_그대로() throws Exception {
        User viewer = owner("조회자", false);
        User mint = owner("민트라떼", true);

        search(viewer, "민트")
                .andExpect(jsonPath("$.result.owners[0].userId").value(mint.getId()))
                .andExpect(jsonPath("$.result.owners[0].nickname").value("민트라떼"))
                .andExpect(jsonPath("$.result.owners[0].profileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.owners[0].profileImage.customImageType").value("CAT"));
    }

    // ---- helpers ----

    private ResultActions search(User viewer, String nickname) throws Exception {
        return ok(perform(get("/api/map/search").param("nickname", nickname), viewer))
                .andExpect(jsonPath("$.isSuccess").value(true));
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

    private User saveUser(String nickname) {
        return userRepository.save(User.builder()
                .nickname(nickname)
                .email("owner-search-" + System.nanoTime() + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    /** nickname 사용자를 만들고 그 사람이 소유한 지도 하나를 만든다. discoverable = 그 지도의 찾기 허용 */
    private User owner(String nickname, boolean discoverable) {
        User user = saveUser(nickname);
        Map map = Map.builder()
                .title(nickname + "의 지도")
                .description("설명")
                .default_authority(MapAuthority.READ)
                .discoverable(discoverable)
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(user).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        mapRepository.save(map);
        sync();
        return user;
    }
}
