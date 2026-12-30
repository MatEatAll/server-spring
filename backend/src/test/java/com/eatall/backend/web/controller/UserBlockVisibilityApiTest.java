package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.FcmService;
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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 사용자 차단 (두 번째 PR): 같은 지도 멤버일 때 가림 범위(설계 B1 + N1, PL 결정 6).
 * 차단한 사람에게만 상대 리뷰가 안 보이고(R1·R2) 멤버 목록·마커·내 지도 목록에서 이름이 '차단한 사용자'로 가려진다.
 * 멤버는 그대로이고, 차단당한 사람 화면은 바뀌지 않는다. 실제 DB(H2)로 JPQL까지 확인한다.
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
@DisplayName("사용자 차단 - 리뷰 숨김·이름 가림 (#204)")
class UserBlockVisibilityApiTest {

    private static final String BLOCKED_NICKNAME = "차단한 사용자";
    private static final String WITHDRAWN_NICKNAME = "존재하지 않는 회원입니다";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapParticipationRepository mapParticipationRepository;
    @Autowired
    private EntityManager entityManager;

    @MockitoBean
    private FcmService fcmService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    // ===== R1·R2 리뷰 숨김 =====

    @Test
    @DisplayName("마커별 리뷰 목록·totalReviews에서 내가 차단한 사람 리뷰가 빠진다. 다른 멤버·탈퇴 작성자 리뷰는 그대로")
    void 마커별_리뷰목록과_totalReviews에서_차단한_사람_리뷰_빠짐() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/reviews/marker/" + f.marker.getId()), f.me))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.totalReviews").value(2))
                .andExpect(jsonPath("$.result.reviews", hasSize(2)))
                .andExpect(jsonPath("$.result.reviews[*].reviewId",
                        containsInAnyOrder(f.otherReview.getId().intValue(), f.orphanReview.getId().intValue())));
    }

    @Test
    @DisplayName("차단당한 사람과 다른 멤버에게는 리뷰가 모두 보인다(차단은 한 방향)")
    void 차단당한_쪽과_다른_멤버에게는_그대로_보임() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/reviews/marker/" + f.marker.getId()), f.blocked))
                .andExpect(jsonPath("$.result.totalReviews").value(3))
                .andExpect(jsonPath("$.result.reviews", hasSize(3)));
        ok(perform(get("/api/reviews/marker/" + f.marker.getId()), f.other))
                .andExpect(jsonPath("$.result.totalReviews").value(3))
                .andExpect(jsonPath("$.result.reviews", hasSize(3)));
    }

    @Test
    @DisplayName("차단을 풀면 다시 리뷰가 모두 보인다")
    void 차단_풀면_리뷰_다시_보임() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);
        ok(perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .delete("/api/user/blocks/" + f.blocked.getId()), f.me));
        sync();

        ok(perform(get("/api/reviews/marker/" + f.marker.getId()), f.me))
                .andExpect(jsonPath("$.result.totalReviews").value(3))
                .andExpect(jsonPath("$.result.reviews", hasSize(3)));
    }

    @Test
    @DisplayName("내가 차단한 사람의 리뷰 상세는 REVIEW400-1(없음과 같게). 다른 리뷰 상세는 그대로")
    void 차단한_사람_리뷰_상세는_REVIEW400_1() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/reviews/" + f.blockedReview.getId()), f.me))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REVIEW400-1"));
        ok(perform(get("/api/reviews/" + f.otherReview.getId()), f.me))
                .andExpect(jsonPath("$.isSuccess").value(true));
        ok(perform(get("/api/reviews/" + f.orphanReview.getId()), f.me))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.userNickname").value(WITHDRAWN_NICKNAME));
        // 차단당한 사람은 자기 리뷰 상세를 그대로 본다
        ok(perform(get("/api/reviews/" + f.blockedReview.getId()), f.blocked))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    // ===== N1 이름 가림 =====

    @Test
    @DisplayName("멤버 목록: 내가 차단한 멤버는 nickname '차단한 사용자', profileImage null, blockedByMe true, userId·authority 그대로. 멤버 수는 그대로")
    void 멤버목록_차단한_사람_이름_가림_blockedByMe_멤버유지() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/map/" + f.map.getId() + "/members"), f.me))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.members", hasSize(3)))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.blocked.getId() + ")].nickname").value(BLOCKED_NICKNAME))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.blocked.getId() + ")].profileImage").value((Object) null))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.blocked.getId() + ")].blockedByMe").value(true))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.blocked.getId() + ")].authority").value("EDIT"))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.other.getId() + ")].nickname").value(f.other.getNickname()))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.other.getId() + ")].blockedByMe").value(false))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.other.getId() + ")].profileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.me.getId() + ")].blockedByMe").value(false));
    }

    @Test
    @DisplayName("멤버 목록: 차단하지 않았으면 모든 항목 blockedByMe false, 차단당한 사람 화면에는 차단한 사람 이름이 그대로")
    void 멤버목록_차단당한_쪽은_그대로() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/map/" + f.map.getId() + "/members"), f.blocked))
                .andExpect(jsonPath("$.result.members", hasSize(3)))
                .andExpect(jsonPath("$.result.members[?(@.userId == " + f.me.getId() + ")].nickname").value(f.me.getNickname()))
                .andExpect(jsonPath("$.result.members[?(@.blockedByMe == true)]", hasSize(0)));
    }

    @Test
    @DisplayName("마커 목록·상세·카테고리별 목록: 내가 차단한 사람이 만든 마커는 createUserName '차단한 사용자', createUserId 그대로. 리뷰 수는 그대로(PL 결정 5)")
    void 마커_createUserName_가림() throws Exception {
        Fixture f = fixture();
        block(f.me, f.blocked);

        ok(perform(get("/api/markers/map/" + f.map.getId()), f.me))
                .andExpect(jsonPath("$.result[?(@.markerId == " + f.marker.getId() + ")].createUserName").value(BLOCKED_NICKNAME))
                .andExpect(jsonPath("$.result[?(@.markerId == " + f.marker.getId() + ")].createUserId").value(f.blocked.getId().intValue()))
                .andExpect(jsonPath("$.result[?(@.markerId == " + f.marker.getId() + ")].reviewCount").value(3))
                .andExpect(jsonPath("$.result[?(@.markerId == " + f.otherMarker.getId() + ")].createUserName").value(f.other.getNickname()));
        ok(perform(get("/api/markers/" + f.marker.getId()), f.me))
                .andExpect(jsonPath("$.result.createUserName").value(BLOCKED_NICKNAME))
                .andExpect(jsonPath("$.result.createUserId").value(f.blocked.getId()));
        ok(perform(get("/api/markers/map/" + f.map.getId() + "/category/1"), f.me))
                .andExpect(jsonPath("$.result[?(@.markerId == " + f.marker.getId() + ")].createUserName").value(BLOCKED_NICKNAME));

        // 차단당한 사람·다른 멤버에게는 원래 이름
        ok(perform(get("/api/markers/" + f.marker.getId()), f.other))
                .andExpect(jsonPath("$.result.createUserName").value(f.blocked.getNickname()));
        ok(perform(get("/api/markers/" + f.marker.getId()), f.blocked))
                .andExpect(jsonPath("$.result.createUserName").value(f.blocked.getNickname()));
    }

    @Test
    @DisplayName("내 지도 목록: 내가 차단한 사람이 소유자인 지도는 nickname '차단한 사용자', profileImage null. 내 지도·다른 지도는 그대로")
    void 내지도목록_소유자_차단시_가림() throws Exception {
        Fixture f = fixture();
        Map blockedOwnedMap = saveMap("상대 지도", f.blocked);
        join(blockedOwnedMap, f.me, MapAuthority.READ);
        sync();
        block(f.me, f.blocked);

        ok(perform(get("/api/map"), f.me))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + blockedOwnedMap.getId() + ")].nickname").value(BLOCKED_NICKNAME))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + blockedOwnedMap.getId() + ")].profileImage").value((Object) null))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + blockedOwnedMap.getId() + ")].host").value(false))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + f.map.getId() + ")].nickname").value(f.me.getNickname()))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + f.map.getId() + ")].host").value(true));

        // 차단당한 사람의 목록에서 자기 지도는 그대로
        ok(perform(get("/api/map"), f.blocked))
                .andExpect(jsonPath("$.result.maps[?(@.mapId == " + blockedOwnedMap.getId() + ")].nickname").value(f.blocked.getNickname()));
    }

    // ===== R5 알림 받는 사람 고르기 쿼리 =====

    @Test
    @DisplayName("알림 제외 쿼리: 그 지도 멤버 중 행위자를 차단한 사람 id만 준다(다른 지도 멤버·반대 방향 차단은 안 나옴)")
    void 행위자를_차단한_멤버_id_쿼리() throws Exception {
        Fixture f = fixture();
        User outsider = saveUser("outsider");
        block(f.me, f.blocked);           // 멤버 me가 행위자 blocked를 차단
        block(outsider, f.blocked);       // 지도 밖 사람의 차단은 안 나옴
        block(f.blocked, f.other);        // 반대 방향(행위자가 남을 차단)은 안 나옴

        List<Long> ids = mapParticipationRepository.findUserIdsBlockingInMap(f.map.getId(), f.blocked.getId());

        assertThat(ids).containsExactly(f.me.getId());
        assertThat(mapParticipationRepository.findUserIdsBlockingInMap(f.map.getId(), f.other.getId()))
                .containsExactly(f.blocked.getId());
    }

    // ---- fixture ----

    /** me(소유자), blocked(EDIT 멤버), other(EDIT 멤버). blocked가 만든 마커에 blocked·other·탈퇴 작성자 리뷰 1개씩, other가 만든 마커 1개 */
    private Fixture fixture() {
        User me = saveUser("me");
        User blocked = saveUser("blocked");
        User other = saveUser("other");
        Map map = saveMap("함께 쓰는 지도", me);
        join(map, blocked, MapAuthority.EDIT);
        join(map, other, MapAuthority.EDIT);
        Marker marker = saveMarker(map, blocked, "국밥집", "서울 중구 1");
        Marker otherMarker = saveMarker(map, other, "냉면집", "서울 중구 2");
        Review blockedReview = saveReview(marker, blocked);
        Review otherReview = saveReview(marker, other);
        Review orphanReview = saveReview(marker, null);
        sync();
        return new Fixture(me, blocked, other, map, marker, otherMarker, blockedReview, otherReview, orphanReview);
    }

    private record Fixture(User me, User blocked, User other, Map map, Marker marker, Marker otherMarker,
                           Review blockedReview, Review otherReview, Review orphanReview) {
    }

    private void block(User blocker, User target) throws Exception {
        ok(perform(post("/api/user/blocks/" + target.getId()), blocker))
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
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
                .build();
        entityManager.persist(map);
        entityManager.persist(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        return map;
    }

    private void join(Map map, User user, MapAuthority authority) {
        entityManager.persist(MapParticipation.builder()
                .map(map).user(user).role(MapRole.MEMBER).authority(authority).build());
    }

    private Marker saveMarker(Map map, User creator, String name, String roadAddress) {
        Marker marker = Marker.builder()
                .map(map)
                .user(creator)
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress(roadAddress)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        entityManager.persist(marker);
        return marker;
    }

    private Review saveReview(Marker marker, User writer) {
        Review review = Review.builder()
                .marker(marker)
                .user(writer)
                .content("맛있어요")
                .liked(true)
                .disliked(false)
                .build();
        entityManager.persist(review);
        return review;
    }
}
