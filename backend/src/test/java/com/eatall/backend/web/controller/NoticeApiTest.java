package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.NoticeRepository;
import com.eatall.backend.repository.UserRepository;
import com.jayway.jsonpath.JsonPath;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #199 공지사항 API: 앱 조회(GET /api/notices, /api/notices/{id})와 관리자 쓰기(/api/admin/notices).
 * 리포지토리 쿼리(지운 공지 제외, 최신순, 페이지)를 실제 DB(H2)로 확인한다.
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
@DisplayName("공지사항 API (#199)")
class NoticeApiTest {

    private static final String LIST = "/api/notices";
    private static final String ADMIN = "/api/admin/notices";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NoticeRepository noticeRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User admin;
    private User member;

    @BeforeEach
    void setUp() {
        noticeRepository.deleteAll();
        admin = userRepository.save(newUser(RoleType.ROLE_ADMIN));
        member = userRepository.save(newUser(RoleType.ROLE_USER));
    }

    @Test
    @DisplayName("관리자가 올린 공지가 사용자 목록에 최신순으로 보인다 (목록에는 본문 없음)")
    void adminPostedNoticesAppearNewestFirst() throws Exception {
        long first = create("첫 공지", "본문1");
        long second = create("둘째 공지", "본문2");
        // 작성 시각을 확실히 벌려 둔다 (같은 시각이면 id 내림차순)
        setCreatedAt(first, "2026-12-28 09:00:00");
        setCreatedAt(second, "2026-12-29 10:00:00");

        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.notices", hasSize(2)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(second))
                .andExpect(jsonPath("$.result.notices[0].title").value("둘째 공지"))
                .andExpect(jsonPath("$.result.notices[0].createdAt").value("2026-12-29T10:00:00"))
                .andExpect(jsonPath("$.result.notices[0].content").doesNotExist())
                .andExpect(jsonPath("$.result.notices[1].noticeId").value(first))
                .andExpect(jsonPath("$.result.totalElements").value(2))
                .andExpect(jsonPath("$.result.hasNext").value(false));
    }

    @Test
    @DisplayName("관리자가 지운 공지는 목록에서 사라지고 상세·수정·삭제는 NOTICE404-1")
    void deletedNoticeDisappears() throws Exception {
        long keep = create("남길 공지", "본문");
        long gone = create("지울 공지", "본문");

        mockMvc.perform(delete(ADMIN + "/" + gone).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.noticeId").value(gone));
        entityManager.flush();

        // 행은 남고 지운 시각만 채워진다 (소프트 삭제)
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices WHERE id = ? AND deleted_at IS NOT NULL", Long.class, gone)).isEqualTo(1L);

        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices", hasSize(1)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(keep))
                .andExpect(jsonPath("$.result.totalElements").value(1));
        mockMvc.perform(get(LIST + "/" + gone).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("NOTICE404-1"))
                .andExpect(jsonPath("$.result").doesNotExist());
        mockMvc.perform(json(put(ADMIN + "/" + gone), "새 제목", "새 본문").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("NOTICE404-1"));
        mockMvc.perform(delete(ADMIN + "/" + gone).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("NOTICE404-1"));
    }

    @Test
    @DisplayName("글이 없으면 빈 목록이 온다")
    void emptyList() throws Exception {
        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.notices", hasSize(0)))
                .andExpect(jsonPath("$.result.page").value(0))
                .andExpect(jsonPath("$.result.size").value(20))
                .andExpect(jsonPath("$.result.totalElements").value(0))
                .andExpect(jsonPath("$.result.totalPages").value(0))
                .andExpect(jsonPath("$.result.hasNext").value(false));
    }

    @Test
    @DisplayName("목록을 나눠 받는다 (size=2: 0쪽 2개·다음 있음, 1쪽 1개·다음 없음)")
    void paging() throws Exception {
        long a = create("A", "본문");
        long b = create("B", "본문");
        long c = create("C", "본문");
        setCreatedAt(a, "2026-12-27 09:00:00");
        setCreatedAt(b, "2026-12-28 09:00:00");
        setCreatedAt(c, "2026-12-29 09:00:00");

        mockMvc.perform(get(LIST).param("page", "0").param("size", "2").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices", hasSize(2)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(c))
                .andExpect(jsonPath("$.result.notices[1].noticeId").value(b))
                .andExpect(jsonPath("$.result.page").value(0))
                .andExpect(jsonPath("$.result.size").value(2))
                .andExpect(jsonPath("$.result.totalElements").value(3))
                .andExpect(jsonPath("$.result.totalPages").value(2))
                .andExpect(jsonPath("$.result.hasNext").value(true));
        mockMvc.perform(get(LIST).param("page", "1").param("size", "2").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices", hasSize(1)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(a))
                .andExpect(jsonPath("$.result.hasNext").value(false));
    }

    @Test
    @DisplayName("상세에서 줄바꿈이 보존된 본문이 온다")
    void detailKeepsLineBreaks() throws Exception {
        String content = "안녕하세요.\n1월 5일 02:00~04:00 점검이 있습니다.\r\n\n감사합니다.";
        long id = create("1월 정기 점검 안내", content);

        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.noticeId").value(id))
                .andExpect(jsonPath("$.result.title").value("1월 정기 점검 안내"))
                .andExpect(jsonPath("$.result.content").value(content))
                .andExpect(jsonPath("$.result.createdAt").exists())
                .andExpect(jsonPath("$.result.updatedAt").exists());
    }

    @Test
    @DisplayName("수정하면 상세에 반영되고 createdAt·목록 순서는 그대로, 응답 updatedAt은 새 값")
    void updateKeepsCreatedAt() throws Exception {
        long older = create("옛 글", "본문");
        long target = create("고칠 글", "본문");
        setCreatedAt(older, "2026-12-29 09:00:00");
        setCreatedAt(target, "2026-12-20 09:00:00");
        jdbcTemplate.update("UPDATE notices SET updated_at = ? WHERE id = ?", "2026-12-20 09:00:00", target);
        entityManager.clear();

        mockMvc.perform(json(put(ADMIN + "/" + target), "고친 제목", "고친\n본문").header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.noticeId").value(target))
                .andExpect(jsonPath("$.result.title").value("고친 제목"))
                .andExpect(jsonPath("$.result.content").value("고친\n본문"))
                .andExpect(jsonPath("$.result.createdAt").value("2026-12-20T09:00:00"))
                // 응답을 만들기 전에 flush해 수정 시각이 반영돼야 한다 (옛 값이 나가면 안 됨)
                .andExpect(jsonPath("$.result.updatedAt").value(org.hamcrest.Matchers.not("2026-12-20T09:00:00")));
        entityManager.clear();

        mockMvc.perform(get(LIST + "/" + target).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.title").value("고친 제목"))
                .andExpect(jsonPath("$.result.content").value("고친\n본문"))
                .andExpect(jsonPath("$.result.createdAt").value("2026-12-20T09:00:00"));
        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(older))
                .andExpect(jsonPath("$.result.notices[1].noticeId").value(target));
    }

    @Test
    @DisplayName("일반 사용자의 작성·수정·삭제는 HTTP 200 + NOTICE403-1, DB는 그대로")
    void normalUserCannotWrite() throws Exception {
        long id = create("관리자 글", "본문");
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(json(post(ADMIN), "몰래 쓴 글", "본문").header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"))
                .andExpect(jsonPath("$.result").doesNotExist());
        mockMvc.perform(json(put(ADMIN + "/" + id), "몰래 고친 제목", "본문").header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"));
        mockMvc.perform(delete(ADMIN + "/" + id).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"));
        // 없는 번호여도 존재 여부를 드러내지 않고 403-1
        mockMvc.perform(delete(ADMIN + "/" + Long.MAX_VALUE).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"));
        entityManager.flush();

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM notices WHERE id = ?", String.class, id)).isEqualTo("관리자 글");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices WHERE deleted_at IS NOT NULL", Long.class)).isZero();
    }

    @Test
    @DisplayName("토큰 없이 조회·작성하면 401 COMMON401")
    void noTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(LIST))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(json(post(ADMIN), "제목", "본문"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        entityManager.flush();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isZero();
    }

    @Test
    @DisplayName("빈 제목은 VALIDATION400-2, 101자 제목·5001자 본문은 VALIDATION400-4")
    void validation() throws Exception {
        mockMvc.perform(json(post(ADMIN), "   ", "본문").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-2"));
        mockMvc.perform(json(post(ADMIN), "가".repeat(101), "본문").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-4"));
        mockMvc.perform(json(post(ADMIN), "제목", "가".repeat(5001)).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-4"));
        mockMvc.perform(json(post(ADMIN), "제목", " \n ").header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("VALIDATION400-2"));
        // 한도 그대로(제목 100자, 본문 5000자)는 저장된다
        mockMvc.perform(json(post(ADMIN), "가".repeat(100), "가".repeat(5000)).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    @Test
    @DisplayName("관리자 토큰으로도 목록·상세를 조회할 수 있다 (관리자 웹 화면용)")
    void adminCanRead() throws Exception {
        long id = create("관리자 조회", "본문");

        mockMvc.perform(get(LIST).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(id));
        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.content").value("본문"));
    }

    private long create(String title, String content) throws Exception {
        String body = mockMvc.perform(json(post(ADMIN), title, content).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.result.noticeId")).longValue();
    }

    private void setCreatedAt(long id, String at) {
        entityManager.flush();
        jdbcTemplate.update("UPDATE notices SET created_at = ? WHERE id = ?", at, id);
        entityManager.clear();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, String title, String content) {
        String body = "{\"title\":" + quote(title) + ",\"content\":" + quote(content) + "}";
        return builder.contentType(MediaType.APPLICATION_JSON).content(body);
    }

    private String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name())).getAccessToken();
    }

    private User newUser(RoleType role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        return User.builder()
                .nickname("nt-" + suffix)
                .email("nt-" + suffix + "@test.local")
                .roleName(role)
                .build();
    }
}
