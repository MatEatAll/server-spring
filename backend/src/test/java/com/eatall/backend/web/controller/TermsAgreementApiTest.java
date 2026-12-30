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
import com.eatall.backend.service.KakaoService;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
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
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 약관 동의 저장·조회 API (POST/GET /api/user/terms-agreements).
 * 실제 DB(H2)·컨트롤러·검증·예외 처리까지 거쳐 저장 규칙과 오류 코드를 확인하고,
 * 동의가 없어도 가입·로그인·리뷰 작성이 지금처럼 되는지(구버전 앱), 탈퇴하면 동의 행이 지워지는지 확인한다.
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
@DisplayName("약관 동의 API (#204)")
class TermsAgreementApiTest {

    private static final String API = "/api/user/terms-agreements";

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
    @Autowired
    private ObjectMapper objectMapper;

    @MockitoBean
    private FcmService fcmService;
    @MockitoBean
    private KakaoService kakaoService;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("토큰 없이 저장·조회하면 401 COMMON401")
    void noTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(API))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(post(API).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agreements\":[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"}]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    @DisplayName("동의한 적 없으면 조회 결과는 빈 배열")
    void emptyWhenNeverAgreed() throws Exception {
        User user = saveUser("empty");

        mockMvc.perform(get(API).header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.agreements", hasSize(0)));
    }

    @Test
    @DisplayName("이용약관·개인정보·만 14세 이상 동의를 판과 서버 시각으로 저장하고 조회한다")
    void saveWithServerTimeAndRead() throws Exception {
        User user = saveUser("save");
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"2027-01-01\"},"
                + "{\"type\":\"PRIVACY_POLICY\",\"version\":\"1.0\"},"
                + "{\"type\":\"AGE_OVER_14\",\"version\":\"1\"}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.agreements", hasSize(3)))
                .andExpect(jsonPath("$.result.agreements[0].type").value("TERMS_OF_SERVICE"))
                .andExpect(jsonPath("$.result.agreements[0].version").value("2027-01-01"))
                .andExpect(jsonPath("$.result.agreements[1].type").value("PRIVACY_POLICY"))
                .andExpect(jsonPath("$.result.agreements[2].type").value("AGE_OVER_14"))
                .andExpect(jsonPath("$.result.agreements[2].version").value("1"));

        assertThat(countRows(user)).isEqualTo(3);
        LocalDateTime agreedAt = jdbcTemplate.queryForObject(
                "SELECT MIN(agreed_at) FROM user_terms_agreement WHERE user_id = ?", Timestamp.class, user.getId())
                .toLocalDateTime();
        assertThat(agreedAt).isAfterOrEqualTo(before).isBeforeOrEqualTo(LocalDateTime.now());

        JsonNode read = readResult(mockMvc.perform(get(API).header("Authorization", bearer(user)))
                .andExpect(status().isOk()));
        assertThat(read.path("agreements")).hasSize(3);
        assertThat(read.path("agreements").get(0).path("agreedAt").asText()).isNotBlank();
    }

    @Test
    @DisplayName("같은 판을 다시 보내면 새 행 없이 처음 동의 시각을 그대로 준다")
    void sameVersionKeepsFirstTime() throws Exception {
        User user = saveUser("same");
        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"2027-01-01\"}]").andExpect(status().isOk());
        entityManager.flush();
        jdbcTemplate.update("UPDATE user_terms_agreement SET agreed_at = ? WHERE user_id = ?",
                Timestamp.valueOf(LocalDateTime.of(2026, 12, 1, 9, 0, 0)), user.getId());
        entityManager.clear();

        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\" 2027-01-01 \"}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.agreements", hasSize(1)))
                .andExpect(jsonPath("$.result.agreements[0].agreedAt").value("2026-12-01T09:00:00"));

        assertThat(countRows(user)).isEqualTo(1);
    }

    @Test
    @DisplayName("판이 다르면 이력을 더하고 조회는 종류별 가장 최근 판만 준다")
    void newVersionAddsHistory() throws Exception {
        User user = saveUser("history");
        agree(user, "[{\"type\":\"privacy_policy\",\"version\":\"1.0\"},{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"}]")
                .andExpect(status().isOk());
        entityManager.flush();
        jdbcTemplate.update("UPDATE user_terms_agreement SET agreed_at = ? WHERE user_id = ?",
                Timestamp.valueOf(LocalDateTime.of(2026, 12, 1, 9, 0, 0)), user.getId());
        entityManager.clear();

        agree(user, "[{\"type\":\"PRIVACY_POLICY\",\"version\":\"1.1\"}]")
                .andExpect(status().isOk());

        assertThat(countRows(user)).isEqualTo(3);
        mockMvc.perform(get(API).header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.agreements", hasSize(2)))
                .andExpect(jsonPath("$.result.agreements[0].type").value("TERMS_OF_SERVICE"))
                .andExpect(jsonPath("$.result.agreements[0].version").value("1"))
                .andExpect(jsonPath("$.result.agreements[1].type").value("PRIVACY_POLICY"))
                .andExpect(jsonPath("$.result.agreements[1].version").value("1.1"));
    }

    @Test
    @DisplayName("없는 약관 종류는 HTTP 200 + TERMS400-1이고 같은 요청의 다른 동의도 저장하지 않는다")
    void unknownTypeIsTerms4001() throws Exception {
        User user = saveUser("unknown");

        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"},{\"type\":\"MARKETING\",\"version\":\"1\"}]")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("TERMS400-1"))
                .andExpect(jsonPath("$.message").value("약관 종류가 올바르지 않습니다."));

        assertThat(countRows(user)).isZero();
    }

    @Test
    @DisplayName("판이 비었으면 VALIDATION400-2, 50자를 넘으면 VALIDATION400-4, 목록이 비었으면 VALIDATION400-3")
    void validation() throws Exception {
        User user = saveUser("valid");

        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"  \"}]")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-2"));
        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"" + "v".repeat(51) + "\"}]")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-4"));
        agree(user, "[]")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-3"));

        assertThat(countRows(user)).isZero();
    }

    @Test
    @DisplayName("약관 동의 없이도 카카오 가입·로그인과 리뷰 작성이 지금처럼 된다 (구버전 앱)")
    void signUpLoginAndReviewWithoutAgreement() throws Exception {
        String email = "kakao-" + suffix + "@test.local";
        given(kakaoService.getUserInfo(anyString()))
                .willReturn(KakaoUserInfoDTO.builder().email(email).defaultProfileImage(true).build());
        String authorize = "{\"socialAccessToken\":\"kakao-token\",\"nickname\":\"새회원" + suffix + "\",\"socialType\":\"KAKAO\"}";

        // 가입 (약관 값 없음)
        JsonNode signUp = readResult(mockMvc.perform(post("/api/user/authorize")
                        .contentType(MediaType.APPLICATION_JSON).content(authorize))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200")));
        assertThat(signUp.path("accessToken").asText()).isNotBlank();

        // 로그인 (같은 계정 다시)
        JsonNode login = readResult(mockMvc.perform(post("/api/user/authorize")
                        .contentType(MediaType.APPLICATION_JSON).content(authorize))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true)));
        String accessToken = login.path("accessToken").asText();
        assertThat(accessToken).isNotBlank();

        User member = userRepository.findByEmail(email).orElseThrow();
        assertThat(countRows(member)).isZero();

        // 리뷰 작성 (약관 동의 없음)
        Marker marker = saveMapAndMarker(member);
        MockMultipartFile review = new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
                ("{\"markerId\":" + marker.getId() + ",\"content\":\"맛있어요\",\"liked\":true,\"disliked\":false}")
                        .getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/reviews").file(review).header("Authorization", "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM review WHERE marker_id = ?", Long.class, marker.getId()))
                .isEqualTo(1);
        assertThat(countRows(member)).isZero();
    }

    @Test
    @DisplayName("탈퇴하면 그 사용자의 약관 동의 행이 모두 지워지고 다른 사용자 행은 남는다")
    void withdrawDeletesAgreements() throws Exception {
        User user = saveUser("withdraw");
        User other = saveUser("other");
        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"},{\"type\":\"AGE_OVER_14\",\"version\":\"1\"}]")
                .andExpect(status().isOk());
        agree(user, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"2\"}]").andExpect(status().isOk());
        agree(other, "[{\"type\":\"PRIVACY_POLICY\",\"version\":\"1\"}]").andExpect(status().isOk());
        // 실제 요청처럼 탈퇴는 새 영속성 컨텍스트에서 사용자를 읽는다
        entityManager.flush();
        entityManager.clear();
        assertThat(countRows(user)).isEqualTo(3);

        mockMvc.perform(delete("/api/user/withdraw").header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        entityManager.flush();
        assertThat(countRows(user)).isZero();
        assertThat(countRows(other)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM users WHERE id = ?", Long.class, user.getId()))
                .isZero();
    }

    // ---- helpers ----

    private ResultActions agree(User user, String agreementsJson) throws Exception {
        return mockMvc.perform(post(API)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"agreements\":" + agreementsJson + "}")
                .header("Authorization", bearer(user)));
    }

    private JsonNode readResult(ResultActions actions) throws Exception {
        String body = actions.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        return objectMapper.readTree(body).path("result");
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private long countRows(User user) {
        entityManager.flush();
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM user_terms_agreement WHERE user_id = ?", Long.class, user.getId());
    }

    private User saveUser(String name) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    private Marker saveMapAndMarker(User owner) {
        Map map = Map.builder()
                .title("약관 지도")
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        entityManager.persist(map);
        entityManager.persist(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Marker marker = Marker.builder()
                .map(map)
                .user(owner)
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
