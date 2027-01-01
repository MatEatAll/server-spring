package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.ReportRepository;
import com.eatall.backend.service.FcmService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.test.context.TestSecurityContextHolder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 신고 API 테스트(ReportApiTest, AdminReportApiTest)가 함께 쓰는 준비 도구.
 * 실제 DB(H2)에 사용자·지도·마커·리뷰를 저장하고, 토큰을 붙여 MockMvc로 부른다.
 */
abstract class ReportApiTestSupport {

    static final String REPORTS = "/api/reports";
    static final String ADMIN_REPORTS = "/api/admin/reports";

    @Autowired
    MockMvc mockMvc;
    @Autowired
    JwtTokenProvider jwtTokenProvider;
    @Autowired
    EntityManager entityManager;
    @Autowired
    ObjectMapper objectMapper;
    @Autowired
    ReportRepository reportRepository;

    @MockitoBean
    FcmService fcmService;

    final String suffix = UUID.randomUUID().toString().substring(0, 8);

    /**
     * 앞에서 같은 스레드로 돈 테스트가 SecurityContextHolder에 남긴 인증을 지운다.
     * spring-security-test는 MockMvc 요청마다 TestSecurityContextHolder의 인증을 넣는데,
     * 그 값이 비어 있으면 SecurityContextHolder에서 가져온다. 남은 인증이 있으면
     * 토큰 없는 요청도 인증된 것으로 처리되어 401 단언이 200이 된다(#204 QA D1).
     */
    @BeforeEach
    void clearLeftoverAuthentication() {
        SecurityContextHolder.clearContext();
        TestSecurityContextHolder.clearContext();
    }

    // ---- 요청 ----

    ResultActions perform(MockHttpServletRequestBuilder request, User user) throws Exception {
        String token = jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name())).getAccessToken();
        return mockMvc.perform(request.header("Authorization", "Bearer " + token));
    }

    ResultActions json(MockHttpServletRequestBuilder request, User user, String body) throws Exception {
        return perform(request.contentType(MediaType.APPLICATION_JSON).content(body), user);
    }

    ResultActions report(User reporter, String targetType, Long targetId, String reason, String detail) throws Exception {
        String body = "{\"targetType\":" + quote(targetType) + ",\"targetId\":" + targetId
                + ",\"reason\":" + quote(reason) + ",\"detail\":" + quote(detail) + "}";
        return json(post(REPORTS), reporter, body).andExpect(status().isOk());
    }

    /** 신고하고 reportId를 돌려준다(성공이어야 함) */
    Long reportOk(User reporter, String targetType, Long targetId, String reason) throws Exception {
        String body = report(reporter, targetType, targetId, reason, null).andReturn().getResponse().getContentAsString();
        JsonNode node = objectMapper.readTree(body);
        if (!node.path("isSuccess").asBoolean()) {
            throw new AssertionError("신고 실패: " + body);
        }
        sync();
        return node.at("/result/reportId").asLong();
    }

    ResultActions resolve(User admin, Long reportId, String body) throws Exception {
        return json(post(ADMIN_REPORTS + "/" + reportId + "/resolve"), admin, body).andExpect(status().isOk());
    }

    static String quote(String value) {
        return value == null ? "null" : "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    // ---- 데이터 ----

    void sync() {
        entityManager.flush();
        entityManager.clear();
    }

    User saveUser(String name) {
        return saveUser(name, RoleType.ROLE_USER);
    }

    User saveUser(String name, RoleType role) {
        User user = User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(role)
                .customImageType(ImageType.CAT)
                .build();
        entityManager.persist(user);
        return user;
    }

    User saveUserWithUploadedProfile(String name, String profileImageUrl) {
        User user = User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .profileImage(profileImageUrl)
                .build();
        entityManager.persist(user);
        return user;
    }

    Map saveMap(String title, User owner) {
        Map map = Map.builder()
                .title(title)
                .description(title + " 설명")
                .default_authority(MapAuthority.EDIT)
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        entityManager.persist(map);
        return map;
    }

    void join(Map map, User member) {
        entityManager.persist(MapParticipation.builder()
                .map(map).user(member).role(MapRole.MEMBER).authority(MapAuthority.EDIT).build());
    }

    Marker saveMarker(Map map, User creator, String name) {
        Marker marker = Marker.builder()
                .map(map)
                .user(creator)
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress("서울 중구 " + name + " " + suffix)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        entityManager.persist(marker);
        return marker;
    }

    Review saveReview(Marker marker, User writer, String content, String... pictureUrls) {
        Review review = Review.builder()
                .marker(marker)
                .user(writer)
                .content(content)
                .liked(true)
                .disliked(false)
                .build();
        for (String url : pictureUrls) {
            review.addPicture(ReviewPicture.builder().picture(url).build());
        }
        entityManager.persist(review);
        entityManager.persist(ReviewCategory.builder().review(review).tag(ReviewTag.GOOD_TASTE).build());
        return review;
    }

    Report reportRow(Long reportId) {
        // 요청은 테스트 트랜잭션에 합쳐져 커밋되지 않으므로, 바뀐 값을 DB에 내보낸 뒤 다시 읽는다
        sync();
        return reportRepository.findById(reportId).orElseThrow();
    }

    void setReportedAt(Long reportId, LocalDateTime reportedAt) {
        entityManager.flush();
        entityManager.createNativeQuery("UPDATE report SET reported_at = :t WHERE id = :id")
                .setParameter("t", reportedAt)
                .setParameter("id", reportId)
                .executeUpdate();
        entityManager.clear();
    }

    long count(String sql, Object... args) {
        entityManager.flush();
        var query = entityManager.createNativeQuery(sql);
        for (int i = 0; i < args.length; i++) {
            query.setParameter(i + 1, args[i]);
        }
        return ((Number) query.getSingleResult()).longValue();
    }
}
