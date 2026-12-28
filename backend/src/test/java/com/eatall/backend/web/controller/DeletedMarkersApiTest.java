package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.converter.MarkerConverter;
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
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #185 삭제된 마커 목록 API (GET /api/markers/deleted)
 * 목록 기준(2회차): 내가 지금 ALL 권한을 가진 지도의, 삭제 후 30일 이내 마커(등록자·삭제자와 무관,
 * 복구 API의 권한 확인과 같은 조건). 항목마다 mapId·mapTitle·reviewCount(지금 남아 있는 리뷰 수)가
 * 채워지는지와 deletionReason이 null로 남는지를 실제 DB(H2)로 확인한다.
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
@DisplayName("삭제된 마커 목록 API (GET /api/markers/deleted)")
class DeletedMarkersApiTest {

    private static final String API = "/api/markers/deleted";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("내가 ALL 권한인 지도의 30일 이내 삭제 마커만, 항목마다 지도 id·이름과 남아 있는 리뷰 수를 주고 deletionReason은 null이다")
    void returnsMapInfoAndReviewCount() throws Exception {
        User me = saveUser("me");
        User other = saveUser("other");
        Map lunchMap = saveMap("회사 점심 지도", me);
        Map dinnerMap = saveMap("저녁 지도", me);
        Map othersMap = saveMap("남의 지도", other);                                               // 내가 참여하지 않은 지도

        Marker deletedWithTwoReviews = saveMarker(lunchMap, me, "을지로 국밥", "서울 중구 을지로 1", true);
        saveReview(deletedWithTwoReviews, me);
        saveReview(deletedWithTwoReviews, other);
        Marker deletedWithOneReview = saveMarker(dinnerMap, me, "종로 냉면", "서울 종로구 종로 2", true);
        saveReview(deletedWithOneReview, me);
        Marker active = saveMarker(lunchMap, me, "활성 마커", "서울 중구 을지로 3", false);       // 활성 → 제외
        saveReview(active, me);
        Marker othersDeleted = saveMarker(othersMap, other, "남의 마커", "서울 중구 을지로 4", true); // 참여하지 않은 지도 → 제외
        saveReview(othersDeleted, other);
        Marker expired = saveMarker(dinnerMap, me, "오래된 마커", "서울 종로구 종로 5", true);      // 31일 전 삭제 → 제외
        saveReview(expired, me);
        entityManager.flush();

        jdbcTemplate.update("UPDATE marker SET deleted_at = ? WHERE id = ?",
                LocalDateTime.now().minusDays(31), expired.getId());
        jdbcTemplate.update("UPDATE marker SET deleted_at = ? WHERE id = ?",
                LocalDateTime.of(2026, 12, 27, 20, 45, 10), deletedWithTwoReviews.getId());
        entityManager.clear();

        Long x = deletedWithTwoReviews.getId();
        Long y = deletedWithOneReview.getId();
        String itemX = "$.result[?(@.markerId == " + x + ")]";
        String itemY = "$.result[?(@.markerId == " + y + ")]";

        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result", hasSize(2)))
                .andExpect(jsonPath("$.result[*].markerId", containsInAnyOrder(x.intValue(), y.intValue())))
                // 새 필드: 지도 id·이름
                .andExpect(jsonPath(itemX + ".mapId", contains(lunchMap.getId().intValue())))
                .andExpect(jsonPath(itemX + ".mapTitle", contains("회사 점심 지도")))
                .andExpect(jsonPath(itemY + ".mapId", contains(dinnerMap.getId().intValue())))
                .andExpect(jsonPath(itemY + ".mapTitle", contains("저녁 지도")))
                // reviewCount: null이 아니라 리뷰 수
                .andExpect(jsonPath(itemX + ".reviewCount", contains(2)))
                .andExpect(jsonPath(itemY + ".reviewCount", contains(1)))
                // deletionReason: 키는 있고 값은 null
                .andExpect(jsonPath("$.result[0].deletionReason").hasJsonPath())
                .andExpect(jsonPath("$.result[0].deletionReason").value(nullValue()))
                .andExpect(jsonPath("$.result[1].deletionReason").hasJsonPath())
                .andExpect(jsonPath("$.result[1].deletionReason").value(nullValue()))
                // 기존 필드 이름·값 유지
                .andExpect(jsonPath(itemX + ".markerName", contains("을지로 국밥")))
                .andExpect(jsonPath(itemX + ".roadAddress", contains("서울 중구 을지로 1")))
                .andExpect(jsonPath(itemX + ".deletedAt", contains("2026-12-27T20:45:10")))
                .andExpect(jsonPath(itemX + ".restorableUntil", contains("2027-01-26T20:45:10")));
    }

    @Test
    @DisplayName("삭제 뒤 리뷰 작성자가 리뷰를 지우면 reviewCount도 줄어든다 (지금 남아 있는 리뷰 수)")
    void reviewCountIsCurrentRemainingReviews() throws Exception {
        User me = saveUser("me2");
        Map map = saveMap("내 지도", me);
        Marker deleted = saveMarker(map, me, "삭제된 마커", "서울 중구 을지로 9", true);
        saveReview(deleted, me);
        Review removedLater = saveReview(deleted, me);
        entityManager.flush();

        jdbcTemplate.update("DELETE FROM review WHERE id = ?", removedLater.getId());
        entityManager.clear();

        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(1)))
                .andExpect(jsonPath("$.result[0].markerId").value(deleted.getId()))
                .andExpect(jsonPath("$.result[0].reviewCount").value(1))
                .andExpect(jsonPath("$.result[0].mapId").value(map.getId()))
                .andExpect(jsonPath("$.result[0].mapTitle").value("내 지도"));
    }

    @Test
    @DisplayName("주인이 멤버(EDIT) 마커를 지우면 주인 목록에 나오고 되돌릴 수 있으며, ALL이 아닌 등록자 목록에는 나오지 않는다")
    void ownerSeesMemberMarkerButNonAllRegistrantDoesNot() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("공유 지도", owner);
        addParticipant(map, member, MapRole.MEMBER, MapAuthority.EDIT);
        Marker membersMarker = saveMarker(map, member, "멤버가 등록한 마커", "서울 중구 을지로 11", true); // 주인이 지웠다고 봄
        saveReview(membersMarker, member);
        saveReview(membersMarker, owner);
        entityManager.flush();
        entityManager.clear();

        // 주인(ALL) 목록에 나온다
        mockMvc.perform(get(API).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(1)))
                .andExpect(jsonPath("$.result[0].markerId").value(membersMarker.getId()))
                .andExpect(jsonPath("$.result[0].mapId").value(map.getId()))
                .andExpect(jsonPath("$.result[0].mapTitle").value("공유 지도"))
                .andExpect(jsonPath("$.result[0].reviewCount").value(2));

        // 등록자지만 EDIT인 멤버 목록에는 안 나온다
        mockMvc.perform(get(API).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(0)));

        // 목록과 복구 권한이 같은 기준: 멤버는 복구 불가(MAP400-2), 주인은 복구 가능
        mockMvc.perform(post("/api/markers/" + membersMarker.getId() + "/restore").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-2"));
        mockMvc.perform(post("/api/markers/" + membersMarker.getId() + "/restore").header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    @Test
    @DisplayName("ALL 멤버(주인 아님)에게는 나오고, 강퇴된 등록자·READ 등록자·ALL이 아닌 OWNER 역할에게는 나오지 않는다 (복구 권한과 같은 조건)")
    void listFollowsAllAuthorityNotRegistrantOrRole() throws Exception {
        User owner = saveUser("owner2");
        User allMember = saveUser("allMember");
        User readMember = saveUser("readMember");
        User kicked = saveUser("kicked");
        User editOwner = saveUser("editOwner");
        Map map = saveMap("모임 지도", owner);
        addParticipant(map, allMember, MapRole.MEMBER, MapAuthority.ALL);
        addParticipant(map, readMember, MapRole.MEMBER, MapAuthority.READ);
        // 복구 권한은 역할이 아니라 authority만 본다: OWNER 역할이라도 authority가 ALL이 아니면 복구 불가 → 목록에도 없음
        Map editOwnerMap = saveMapWithOwnerAuthority("권한 낮은 주인 지도", editOwner, MapAuthority.EDIT);

        Marker byKicked = saveMarker(map, kicked, "강퇴된 사람 마커", "서울 중구 을지로 21", true);  // kicked는 참여 정보 없음(강퇴됨)
        saveReview(byKicked, kicked);
        Marker byReader = saveMarker(map, readMember, "READ 멤버 마커", "서울 중구 을지로 22", true);
        saveReview(byReader, readMember);
        Marker inEditOwnerMap = saveMarker(editOwnerMap, editOwner, "권한 낮은 주인 마커", "서울 중구 을지로 23", true);
        saveReview(inEditOwnerMap, editOwner);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get(API).header("Authorization", bearer(allMember)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(2)))
                .andExpect(jsonPath("$.result[*].markerId",
                        containsInAnyOrder(byKicked.getId().intValue(), byReader.getId().intValue())));
        mockMvc.perform(get(API).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.result", hasSize(2)));
        mockMvc.perform(get(API).header("Authorization", bearer(kicked)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result", hasSize(0)));
        mockMvc.perform(get(API).header("Authorization", bearer(readMember)))
                .andExpect(jsonPath("$.result", hasSize(0)));
        mockMvc.perform(get(API).header("Authorization", bearer(editOwner)))
                .andExpect(jsonPath("$.result", hasSize(0)));
        // 같은 사람의 복구도 실패한다 (목록에 없으면 복구 불가)
        mockMvc.perform(post("/api/markers/" + inEditOwnerMap.getId() + "/restore").header("Authorization", bearer(editOwner)))
                .andExpect(jsonPath("$.code").value("MAP400-2"));
        mockMvc.perform(post("/api/markers/" + byKicked.getId() + "/restore").header("Authorization", bearer(kicked)))
                .andExpect(jsonPath("$.code").value("MAP403-1"));
    }

    @Test
    @DisplayName("삭제한 마커가 없으면 빈 목록")
    void emptyWhenNoDeletedMarker() throws Exception {
        User me = saveUser("lonely");

        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result", hasSize(0)));
    }

    @Test
    @DisplayName("#193 삭제된 마커의 foodCategory는 지우기 전 지도 마커 목록(GET /api/markers/map/{mapId})의 foodCategory와 같은 값·형식이다")
    void foodCategoryMatchesMapMarkerList() throws Exception {
        User me = saveUser("food");
        Map map = saveMap("음식 지도", me);
        Marker cafe = saveMarker(map, me, "을지로 카페", "서울 중구 을지로 31", false, FoodType.CAFE);
        saveReview(cafe, me);
        Marker seafood = saveMarker(map, me, "을지로 횟집", "서울 중구 을지로 32", false, FoodType.SEAFOOD);
        saveReview(seafood, me);
        entityManager.flush();
        entityManager.clear();

        Long cafeId = cafe.getId();
        Long seafoodId = seafood.getId();

        // 지우기 전 지도 마커 목록의 foodCategory를 읽어 둔다
        String mapBody = mockMvc.perform(get("/api/markers/map/" + map.getId()).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        List<Object> cafeBefore = JsonPath.read(mapBody, "$.result[?(@.markerId == " + cafeId + ")].foodCategory");
        List<Object> seafoodBefore = JsonPath.read(mapBody, "$.result[?(@.markerId == " + seafoodId + ")].foodCategory");
        assertThat(cafeBefore).containsExactly("CAFE");
        assertThat(seafoodBefore).containsExactly("SEAFOOD");

        // 리뷰가 있으므로 soft delete
        mockMvc.perform(delete("/api/markers/" + cafeId).header("Authorization", bearer(me)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.deletionType").value("SOFT_DELETE"));
        mockMvc.perform(delete("/api/markers/" + seafoodId).header("Authorization", bearer(me)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.deletionType").value("SOFT_DELETE"));
        entityManager.flush();
        entityManager.clear();

        String itemCafe = "$.result[?(@.markerId == " + cafeId + ")]";
        String itemSeafood = "$.result[?(@.markerId == " + seafoodId + ")]";
        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result", hasSize(2)))
                // 새 필드: 지도 마커 목록과 같은 값(enum 이름 문자열)
                .andExpect(jsonPath(itemCafe + ".foodCategory", contains(cafeBefore.toArray())))
                .andExpect(jsonPath(itemSeafood + ".foodCategory", contains(seafoodBefore.toArray())))
                .andExpect(jsonPath(itemCafe + ".foodCategory", contains("CAFE")))
                .andExpect(jsonPath(itemSeafood + ".foodCategory", contains("SEAFOOD")))
                // 기존 필드 이름·값 유지
                .andExpect(jsonPath(itemCafe + ".markerName", contains("을지로 카페")))
                .andExpect(jsonPath(itemCafe + ".roadAddress", contains("서울 중구 을지로 31")))
                .andExpect(jsonPath(itemCafe + ".reviewCount", contains(1)))
                .andExpect(jsonPath(itemCafe + ".mapId", contains(map.getId().intValue())))
                .andExpect(jsonPath(itemCafe + ".mapTitle", contains("음식 지도")))
                .andExpect(jsonPath(itemCafe + ".deletionReason", contains(nullValue())));
    }

    @Test
    @DisplayName("#193 음식 종류가 없는 마커는 응답 JSON에 \"foodCategory\": null 키가 나온다 (앱이 쓰는 ObjectMapper로 직렬화)")
    void foodCategoryNullIsSerializedWithKey() throws Exception {
        // DB food_category가 NOT NULL이라 API로는 null 마커를 저장할 수 없다 → 변환 결과를 앱의 ObjectMapper 빈으로 직렬화해 확인
        Map map = Map.builder().id(7L).title("회사 점심 지도").build();
        Marker noCategory = Marker.builder()
                .id(42L)
                .map(map)
                .name("종류 없는 마커")
                .roadAddress("서울 중구 을지로 1")
                .isDeleted(true)
                .deletedAt(LocalDateTime.of(2026, 12, 27, 20, 45, 10))
                .build();

        MarkerResponseDTO.DeletedInfo info = MarkerConverter.toDeletedInfoDTO(noCategory, 3L);
        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(info));

        assertThat(json.has("foodCategory")).isTrue();
        assertThat(json.get("foodCategory").isNull()).isTrue();
        // 기존 필드는 그대로
        assertThat(json.get("markerId").asLong()).isEqualTo(42L);
        assertThat(json.get("mapTitle").asText()).isEqualTo("회사 점심 지도");
        assertThat(json.get("reviewCount").asLong()).isEqualTo(3L);
        assertThat(json.has("deletionReason")).isTrue();

        // 종류가 있으면 지도 마커 목록(Info)과 같은 문자열
        Marker korean = Marker.builder()
                .id(43L).map(map).name("국밥").foodCategory(FoodType.KOREAN)
                .isDeleted(true).deletedAt(LocalDateTime.of(2026, 12, 27, 20, 45, 10))
                .build();
        JsonNode deletedJson = objectMapper.readTree(objectMapper.writeValueAsString(MarkerConverter.toDeletedInfoDTO(korean, 1L)));
        JsonNode infoJson = objectMapper.readTree(objectMapper.writeValueAsString(MarkerConverter.toInfoDTO(korean)));
        assertThat(deletedJson.get("foodCategory")).isEqualTo(infoJson.get("foodCategory"));
        assertThat(deletedJson.get("foodCategory").asText()).isEqualTo("KOREAN");
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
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
        return mapRepository.save(map);
    }

    private Map saveMapWithOwnerAuthority(String title, User owner, MapAuthority authority) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(authority).build());
        return mapRepository.save(map);
    }

    private void addParticipant(Map map, User user, MapRole role, MapAuthority authority) {
        entityManager.persist(MapParticipation.builder()
                .map(map).user(user).role(role).authority(authority).build());
    }

    private Marker saveMarker(Map map, User owner, String name, String roadAddress, boolean deleted) {
        return saveMarker(map, owner, name, roadAddress, deleted, FoodType.KOREAN);
    }

    private Marker saveMarker(Map map, User owner, String name, String roadAddress, boolean deleted, FoodType foodCategory) {
        Marker marker = Marker.builder()
                .map(map)
                .user(owner)
                .name(name)
                .foodCategory(foodCategory)
                .roadAddress(roadAddress)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        if (deleted) {
            marker.softDelete();
        }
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
