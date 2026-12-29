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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #190 READ 멤버의 마커 등록(POST /api/markers)·리뷰 작성(POST /api/reviews) 거절
 * 실제 DB(H2)와 컨트롤러·예외 처리까지 거쳐, READ는 HTTP 200 + isSuccess:false + MAP400-2이고 행이 생기지 않으며,
 * EDIT·ALL은 지금처럼 OK200으로 만들어지는지 확인한다.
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
@DisplayName("지도 권한별 마커 등록·리뷰 작성 API (#190)")
class MapWriteAuthorityApiTest {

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

    @Test
    @DisplayName("READ 멤버의 마커 등록은 HTTP 200 + MAP400-2이고 마커가 만들어지지 않는다")
    void readMemberCannotCreateMarker() throws Exception {
        User owner = saveUser("owner");
        User reader = saveUser("reader");
        Map map = saveMap(owner);
        addMember(map, reader, MapAuthority.READ);

        createMarker(reader, map)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-2"))
                .andExpect(jsonPath("$.message").value("지도 수정 권한이 없습니다."));

        assertThat(countMarkers(map)).isZero();
    }

    @ParameterizedTest(name = "{0} 멤버")
    @EnumSource(value = MapAuthority.class, names = {"EDIT", "ALL"})
    @DisplayName("EDIT·ALL 멤버의 마커 등록은 지금처럼 OK200")
    void editAndAllMemberCanCreateMarker(MapAuthority authority) throws Exception {
        User owner = saveUser("owner");
        User writer = saveUser("writer");
        Map map = saveMap(owner);
        addMember(map, writer, authority);

        createMarker(writer, map)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(countMarkers(map)).isEqualTo(1);
    }

    @Test
    @DisplayName("READ 멤버의 리뷰 작성은 HTTP 200 + MAP400-2이고 리뷰가 만들어지지 않는다")
    void readMemberCannotCreateReview() throws Exception {
        User owner = saveUser("owner");
        User reader = saveUser("reader");
        Map map = saveMap(owner);
        addMember(map, reader, MapAuthority.READ);
        Marker marker = saveMarker(map, owner);

        createReview(reader, marker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-2"))
                .andExpect(jsonPath("$.message").value("지도 수정 권한이 없습니다."));

        assertThat(countReviews(marker)).isZero();
    }

    @ParameterizedTest(name = "{0} 멤버")
    @EnumSource(value = MapAuthority.class, names = {"EDIT", "ALL"})
    @DisplayName("EDIT·ALL 멤버의 리뷰 작성은 지금처럼 OK200")
    void editAndAllMemberCanCreateReview(MapAuthority authority) throws Exception {
        User owner = saveUser("owner");
        User writer = saveUser("writer");
        Map map = saveMap(owner);
        addMember(map, writer, authority);
        Marker marker = saveMarker(map, owner);

        createReview(writer, marker)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(countReviews(marker)).isEqualTo(1);
    }

    // ---- helpers ----

    private ResultActions createMarker(User user, Map map) throws Exception {
        String body = "{\"mapId\":" + map.getId() + ",\"title\":\"치킨집\",\"category\":5,"
                + "\"roadAddress\":\"서울 강남구 테헤란로 " + suffix + "\",\"mapx\":1270827520,\"mapy\":375683420}";
        return mockMvc.perform(post("/api/markers")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .header("Authorization", bearer(user)));
    }

    private ResultActions createReview(User user, Marker marker) throws Exception {
        MockMultipartFile review = new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"markerId\":" + marker.getId() + ",\"content\":\"맛있어요\",\"liked\":true,\"disliked\":false}")
                        .getBytes(StandardCharsets.UTF_8));
        return mockMvc.perform(multipart("/api/reviews")
                .file(review)
                .header("Authorization", bearer(user)));
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private long countMarkers(Map map) {
        entityManager.flush();
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM marker WHERE map_id = ?", Long.class, map.getId());
    }

    private long countReviews(Marker marker) {
        entityManager.flush();
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM review WHERE marker_id = ?", Long.class, marker.getId());
    }

    private User saveUser(String name) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    private Map saveMap(User owner) {
        Map map = Map.builder()
                .title("권한 지도")
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        entityManager.persist(map);
        entityManager.persist(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        return map;
    }

    private void addMember(Map map, User user, MapAuthority authority) {
        entityManager.persist(MapParticipation.builder()
                .map(map).user(user).role(MapRole.MEMBER).authority(authority).build());
        entityManager.flush();
        entityManager.clear();
    }

    private Marker saveMarker(Map map, User owner) {
        Marker marker = Marker.builder()
                .map(entityManager.getReference(Map.class, map.getId()))
                .user(entityManager.getReference(User.class, owner.getId()))
                .name("테스트 식당")
                .foodCategory(FoodType.KOREAN)
                .roadAddress("서울 중구 을지로 " + suffix)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        entityManager.persist(marker);
        entityManager.flush();
        entityManager.clear();
        return marker;
    }
}
