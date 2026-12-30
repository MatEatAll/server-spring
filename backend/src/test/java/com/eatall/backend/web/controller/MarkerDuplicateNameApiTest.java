package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.FcmService;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #196 마커 중복 기준: 같은 지도 + 같은 저장 주소 + 맞춘 이름(HTML 문자 한 번 풀기 → 띄어쓰기 모두 빼기 → 소문자).
 * 등록(POST /api/markers, MARKER400-2)·되돌리기(POST /api/markers/{id}/restore, MARKER400-5)·
 * 등록 전 확인(GET /api/markers/map/{mapId}/duplicate-check, name 선택 값)을 실제 DB(H2) 쿼리로 확인한다.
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
@DisplayName("마커 중복 기준 지도+주소+이름 API (#196)")
class MarkerDuplicateNameApiTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private FcmService fcmService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    private User owner;
    private Map map;
    private String address;

    @BeforeEach
    void setUp() {
        owner = saveUser("owner");
        map = saveMap(owner);
        address = "서울 중구 남대문로 81 " + suffix;
    }

    // ---- 등록 ----

    @Test
    @DisplayName("같은 지도·같은 주소·다른 이름이면 등록에 성공한다")
    void 같은_주소_다른_이름_등록_성공() throws Exception {
        saveMarker("스타벅스 롯데백화점점", address, false);

        createMarker("투썸플레이스 롯데백화점점", address)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.name").value("투썸플레이스 롯데백화점점"));

        assertThat(countActive(address)).isEqualTo(2);
    }

    @ParameterizedTest(name = "요청 이름 \"{0}\"")
    @ValueSource(strings = {"스타벅스 롯데점", "스타벅스롯데점", " 스타 벅스  롯데점 ", "STARBUCKS 롯데점",
            "starbucks롯데점", "스타벅스\t롯데점", "스타벅스 롯데점", "스타벅스　롯데점"})
    @DisplayName("같은 주소에서 이름이 같거나 띄어쓰기·대소문자만 다르면 MARKER400-2로 거절한다")
    void 같은_주소_맞춘_이름_같으면_거절(String requestName) throws Exception {
        saveMarker("Starbucks 롯데점", address, false);
        saveMarker("스타벅스 롯데점", address, false);

        createMarker(requestName, address)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MARKER400-2"))
                .andExpect(jsonPath("$.message").value("이미 등록된 마커입니다."));

        assertThat(countActive(address)).isEqualTo(2);
    }

    @Test
    @DisplayName("&로 저장된 이름이 있으면 &amp;로 온 등록을 거절하고, 저장 이름은 그대로다")
    void 앰퍼샌드_엔티티_차이만_있으면_거절() throws Exception {
        saveMarker("피자&파스타", address, false);

        createMarker("피자&amp;파스타", address)
                .andExpect(jsonPath("$.code").value("MARKER400-2"));
        assertThat(countActive(address)).isEqualTo(1);
    }

    @Test
    @DisplayName("#189 이전처럼 &amp;가 남은 채 저장된 이름과도 맞춰 거절한다")
    void 옛_저장_이름_HTML_문자_중복_거절() throws Exception {
        saveMarker("피자&amp;파스타", address, false);

        createMarker("피자 & 파스타", address)
                .andExpect(jsonPath("$.code").value("MARKER400-2"));
        assertThat(countActive(address)).isEqualTo(1);
    }

    @Test
    @DisplayName("같은 이름·다른 주소는 지금처럼 등록된다")
    void 같은_이름_다른_주소_등록_성공() throws Exception {
        saveMarker("스타벅스", address, false);

        createMarker("스타벅스", address + " 2층")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));
    }

    @Test
    @DisplayName("다른 지도에 같은 주소·같은 이름이 있어도 등록된다")
    void 다른_지도_같은_주소_같은_이름_등록_성공() throws Exception {
        Map otherMap = saveMap(owner);
        saveMarkerIn(otherMap, "스타벅스", address, false);

        createMarker("스타벅스", address)
                .andExpect(jsonPath("$.code").value("OK200"));
    }

    @Test
    @DisplayName("지운(soft delete) 같은 이름 마커는 중복으로 보지 않아 다시 등록된다")
    void 지운_뒤_같은_이름_다시_등록_성공() throws Exception {
        saveMarker("스타벅스", address, true);

        createMarker("스타벅스", address)
                .andExpect(jsonPath("$.code").value("OK200"));
        assertThat(countActive(address)).isEqualTo(1);
    }

    // ---- 되돌리기 ----

    @Test
    @DisplayName("같은 주소에 다른 이름 활성 마커가 있어도 되돌리기가 성공한다")
    void 같은_주소_다른_이름_활성_있어도_되돌리기_성공() throws Exception {
        Marker deleted = saveMarker("스타벅스 롯데백화점점", address, true);
        saveMarker("투썸플레이스 롯데백화점점", address, false);

        restore(deleted)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));
        assertThat(countActive(address)).isEqualTo(2);
    }

    @Test
    @DisplayName("같은 주소에 맞춘 이름이 같은 활성 마커가 있으면 되돌리기는 MARKER400-5")
    void 같은_주소_같은_이름_활성_있으면_되돌리기_거절() throws Exception {
        Marker deleted = saveMarker("스타벅스 롯데점", address, true);
        saveMarker("스타벅스롯데점 ", address, false);

        restore(deleted)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MARKER400-5"));
        assertThat(countActive(address)).isEqualTo(1);
    }

    @Test
    @DisplayName("지운 마커를 같은 이름으로 다시 등록한 뒤 옛 마커 되돌리기는 MARKER400-5")
    void 지운_뒤_다시_등록하면_되돌리기_거절() throws Exception {
        Marker deleted = saveMarker("피자&amp;파스타", address, true);
        createMarker("피자&파스타", address).andExpect(jsonPath("$.code").value("OK200"));

        restore(deleted)
                .andExpect(jsonPath("$.code").value("MARKER400-5"));
    }

    // ---- 등록 전 확인 (duplicate-check) ----

    @Test
    @DisplayName("duplicate-check에 name이 없거나 비면 지금처럼 주소만 보고 true")
    void 중복_확인_이름_없으면_주소만() throws Exception {
        saveMarker("스타벅스", address, false);

        duplicateCheck(address, null).andExpect(jsonPath("$.result").value(true));
        duplicateCheck(address, "").andExpect(jsonPath("$.result").value(true));
        duplicateCheck(address, "   ").andExpect(jsonPath("$.result").value(true));
        duplicateCheck(address + " 2층", null).andExpect(jsonPath("$.result").value(false));
    }

    @Test
    @DisplayName("duplicate-check에 name이 있으면 등록과 같은 기준(주소+맞춘 이름)으로 답한다, 로그인 없이")
    void 중복_확인_이름_있으면_주소와_이름() throws Exception {
        saveMarker("피자&amp;파스타", address, false);
        saveMarker("지워진 가게", address, true);

        duplicateCheck(address, "투썸플레이스")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result").value(false));
        duplicateCheck(address, "피자 & 파스타").andExpect(jsonPath("$.result").value(true));
        duplicateCheck(address, "피자&amp;파스타").andExpect(jsonPath("$.result").value(true));
        duplicateCheck(address, "지워진가게").andExpect(jsonPath("$.result").value(false));
        duplicateCheck(address + " 2층", "피자&파스타").andExpect(jsonPath("$.result").value(false));
    }

    // ---- helpers ----

    private ResultActions createMarker(String title, String roadAddress) throws Exception {
        String body = "{\"mapId\":" + map.getId() + ",\"title\":" + json(title) + ",\"category\":5,"
                + "\"roadAddress\":" + json(roadAddress) + ",\"mapx\":1269811080,\"mapy\":375649540}";
        return mockMvc.perform(post("/api/markers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("Authorization", bearer(owner)));
    }

    private ResultActions restore(Marker marker) throws Exception {
        return mockMvc.perform(post("/api/markers/" + marker.getId() + "/restore")
                .header("Authorization", bearer(owner)));
    }

    private ResultActions duplicateCheck(String roadAddress, String name) throws Exception {
        var request = get("/api/markers/map/" + map.getId() + "/duplicate-check").param("roadAddress", roadAddress);
        if (name != null) {
            request = request.param("name", name);
        }
        return mockMvc.perform(request);
    }

    private static String json(String value) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7E) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.append('"').toString();
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private long countActive(String roadAddress) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM marker WHERE map_id = ? AND road_address = ? AND is_deleted = false",
                Long.class, map.getId(), roadAddress);
    }

    private User saveUser(String name) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    private Map saveMap(User mapOwner) {
        Map newMap = Map.builder()
                .title("중복 기준 지도")
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        entityManager.persist(newMap);
        entityManager.persist(MapParticipation.builder()
                .map(newMap).user(mapOwner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        entityManager.flush();
        return newMap;
    }

    private Marker saveMarker(String name, String roadAddress, boolean deleted) {
        return saveMarkerIn(map, name, roadAddress, deleted);
    }

    // 저장 이름은 가공 없이 그대로 넣는다(#189 이전 &amp; 저장 행 재현 포함).
    private Marker saveMarkerIn(Map targetMap, String name, String roadAddress, boolean deleted) {
        Marker marker = Marker.builder()
                .map(entityManager.getReference(Map.class, targetMap.getId()))
                .user(entityManager.getReference(User.class, owner.getId()))
                .name(name)
                .foodCategory(FoodType.WESTERN)
                .roadAddress(roadAddress)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        if (deleted) {
            marker.softDelete();
        }
        entityManager.persist(marker);
        entityManager.flush();
        entityManager.clear();
        return marker;
    }
}
