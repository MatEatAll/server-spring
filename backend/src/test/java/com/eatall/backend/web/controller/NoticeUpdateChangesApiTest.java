package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.NoticeRepository;
import com.eatall.backend.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #214 공지 종류(type)·변화 목록(changes)·그림·앱 버전.
 * 실제 DB(H2)·실제 파일로 확인한다. 수정 때 빠진 그림은 커밋 뒤에 지우므로 클래스에 @Transactional을 두지 않고
 * 만든 데이터·파일은 @AfterEach에서 지운다. 업로드 폴더는 저장소 안 build/ 아래(무시 목록)에 둔다.
 */
@SpringBootTest(properties = {
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/build/test-notice-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
@AutoConfigureMockMvc
@DisplayName("공지 종류·변화 목록·그림·앱 버전 (#214)")
class NoticeUpdateChangesApiTest {

    private static final Path UPLOAD_DIR = Paths.get(System.getProperty("user.dir"), "build", "test-notice-images");
    private static final String LIST = "/api/notices";
    private static final String ADMIN = "/api/admin/notices";
    private static final String IMAGES = ADMIN + "/images";
    private static final String BASE_URL = "/api/reviews/images";

    @DynamicPropertySource
    static void 업로드_폴더(DynamicPropertyRegistry registry) {
        registry.add("file.review-upload.path", UPLOAD_DIR::toString);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private NoticeRepository noticeRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private ObjectMapper objectMapper;

    private final List<Long> userIds = new ArrayList<>();
    private User admin;
    private User member;

    @BeforeEach
    void setUp() throws IOException {
        Files.createDirectories(UPLOAD_DIR);
        clearUploadDir();
        noticeRepository.deleteAll();
        admin = saveUser(RoleType.ROLE_ADMIN);
        member = saveUser(RoleType.ROLE_USER);
    }

    @AfterEach
    void cleanUp() throws IOException {
        noticeRepository.deleteAll();
        userIds.forEach(id -> userRepository.findById(id).ifPresent(userRepository::delete));
        clearUploadDir();
    }

    @AfterAll
    static void removeUploadDir() throws IOException {
        if (Files.exists(UPLOAD_DIR)) {
            try (Stream<Path> paths = Files.walk(UPLOAD_DIR)) {
                paths.sorted(Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    // ---- 완료 기준 1: type이 없는 기존 공지는 NOTICE ----

    @Test
    @DisplayName("type 칸이 비어 있는 기존 공지는 목록·상세에서 NOTICE, changeCount 0, changes [], appVersion null로 온다")
    void 기존_공지는_NOTICE로_응답한다() throws Exception {
        jdbcTemplate.update("INSERT INTO notices (title, content, created_at, updated_at) VALUES (?, ?, ?, ?)",
                "옛 공지", "옛 본문", "2026-12-29 10:00:00", "2026-12-29 10:05:00");
        Long id = jdbcTemplate.queryForObject("SELECT id FROM notices WHERE title = '옛 공지'", Long.class);
        assertThat(jdbcTemplate.queryForObject("SELECT type FROM notices WHERE id = ?", String.class, id)).isNull();

        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.notices", hasSize(1)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(id))
                .andExpect(jsonPath("$.result.notices[0].title").value("옛 공지"))
                .andExpect(jsonPath("$.result.notices[0].createdAt").value("2026-12-29T10:00:00"))
                .andExpect(jsonPath("$.result.notices[0].type").value("NOTICE"))
                .andExpect(jsonPath("$.result.notices[0].changeCount").value(0))
                .andExpect(jsonPath("$.result.notices[0]", hasKey("appVersion")))
                .andExpect(jsonPath("$.result.notices[0].appVersion").value(nullValue()));

        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.noticeId").value(id))
                .andExpect(jsonPath("$.result.title").value("옛 공지"))
                .andExpect(jsonPath("$.result.content").value("옛 본문"))
                .andExpect(jsonPath("$.result.createdAt").value("2026-12-29T10:00:00"))
                .andExpect(jsonPath("$.result.updatedAt").value("2026-12-29T10:05:00"))
                .andExpect(jsonPath("$.result.type").value("NOTICE"))
                .andExpect(jsonPath("$.result.appVersion").value(nullValue()))
                .andExpect(jsonPath("$.result.changes", hasSize(0)));
    }

    // ---- 완료 기준 2: 변화 3개(그림 1장) UPDATE ----

    @Test
    @DisplayName("변화 3개(그림 1장) UPDATE 공지: 목록 UPDATE·changeCount 3, 상세는 보낸 순서 그대로, 그림 없는 변화는 null")
    void 변화_3개_업데이트_공지를_저장하고_조회한다() throws Exception {
        String light = uploadImage(admin, image("light.png", new byte[]{1, 2, 3}));

        // kind 순서(NEW, BETTER, FIXED)와 다르게 보내 관리자 순서가 지켜지는지 본다
        long id = createOk(body("UPDATE", "1.4.0 업데이트", null, "1.4.0", List.of(
                change("FIXED", "리뷰 사진이 가끔 안 보이던 문제", "고쳤어요", light, null),
                change("NEW", "지도에 대표 사진을 달 수 있어요", null, null, null),
                change("BETTER", "공지 화면이 더 빨라졌어요", null, null, null))));

        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices", hasSize(1)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(id))
                .andExpect(jsonPath("$.result.notices[0].type").value("UPDATE"))
                .andExpect(jsonPath("$.result.notices[0].changeCount").value(3))
                .andExpect(jsonPath("$.result.notices[0].appVersion").value("1.4.0"));

        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.type").value("UPDATE"))
                .andExpect(jsonPath("$.result.title").value("1.4.0 업데이트"))
                .andExpect(jsonPath("$.result.content").value(""))
                .andExpect(jsonPath("$.result.appVersion").value("1.4.0"))
                .andExpect(jsonPath("$.result.changes", hasSize(3)))
                .andExpect(jsonPath("$.result.changes[0].kind").value("FIXED"))
                .andExpect(jsonPath("$.result.changes[0].text").value("리뷰 사진이 가끔 안 보이던 문제"))
                .andExpect(jsonPath("$.result.changes[0].note").value("고쳤어요"))
                .andExpect(jsonPath("$.result.changes[0].imageUrl").value(light))
                .andExpect(jsonPath("$.result.changes[0].imageDarkUrl").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[1].kind").value("NEW"))
                .andExpect(jsonPath("$.result.changes[1]", hasKey("note")))
                .andExpect(jsonPath("$.result.changes[1].note").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[1]", hasKey("imageUrl")))
                .andExpect(jsonPath("$.result.changes[1].imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[1]", hasKey("imageDarkUrl")))
                .andExpect(jsonPath("$.result.changes[1].imageDarkUrl").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[2].kind").value("BETTER"))
                .andExpect(jsonPath("$.result.changes[2].imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[2].imageDarkUrl").value(nullValue()));
    }

    @Test
    @DisplayName("어두운 그림만 있는 변화도 저장된다 (두 그림은 각각 선택)")
    void 어두운_그림만_있는_변화도_저장된다() throws Exception {
        String dark = uploadImage(admin, image("dark.webp", new byte[]{9}));

        long id = createOk(body("UPDATE", null, null, null, List.of(change("NEW", "다크 모드 그림", null, null, dark))));

        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.changes[0].imageUrl").value(nullValue()))
                .andExpect(jsonPath("$.result.changes[0].imageDarkUrl").value(dark));
    }

    // ---- 완료 기준 3: NOTICE는 지금처럼, UPDATE는 content 없이 ----

    @Test
    @DisplayName("type 없이 제목·본문만 보내면(지금 관리자 웹) NOTICE로 저장되고 changeCount 0, changes []")
    void 기존_요청은_NOTICE로_저장된다() throws Exception {
        long id = createOk(body(null, "1월 정기 점검 안내", "안녕하세요.\n점검이 있습니다.", null, null));

        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices[0].noticeId").value(id))
                .andExpect(jsonPath("$.result.notices[0].title").value("1월 정기 점검 안내"))
                .andExpect(jsonPath("$.result.notices[0].type").value("NOTICE"))
                .andExpect(jsonPath("$.result.notices[0].changeCount").value(0));
        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.content").value("안녕하세요.\n점검이 있습니다."))
                .andExpect(jsonPath("$.result.type").value("NOTICE"))
                .andExpect(jsonPath("$.result.changes", hasSize(0)));
        assertThat(jdbcTemplate.queryForObject("SELECT type FROM notices WHERE id = ?", String.class, id)).isEqualTo("NOTICE");
    }

    @Test
    @DisplayName("UPDATE는 content가 없어도(키 없음·null·공백만) 저장되고 상세 content는 빈 문자열이다")
    void 업데이트는_content_없이_저장된다() throws Exception {
        Map<String, Object> noKey = body("UPDATE", "제목", null, null, List.of(change("NEW", "변화", null, null, null)));
        noKey.remove("content");
        Map<String, Object> nullContent = body("UPDATE", "제목", null, null, List.of(change("NEW", "변화", null, null, null)));
        Map<String, Object> blank = body("UPDATE", "제목", "  \n ", null, List.of(change("NEW", "변화", null, null, null)));

        for (Map<String, Object> request : List.of(noKey, nullContent, blank)) {
            long id = createOk(request);
            mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                    .andExpect(jsonPath("$.result.content").value(""));
            assertThat(jdbcTemplate.queryForObject("SELECT content FROM notices WHERE id = ?", String.class, id)).isEmpty();
        }
    }

    @Test
    @DisplayName("UPDATE 제목이 비면 첫 변화 text(앞뒤 공백 제거)로 채우고, 보내면 보낸 값 그대로 둔다")
    void 업데이트_제목이_비면_첫_변화로_채운다() throws Exception {
        long filled = createOk(body("UPDATE", "  ", null, null, List.of(
                change("NEW", "  첫 변화  ", null, null, null), change("FIXED", "둘째", null, null, null))));
        long kept = createOk(body("UPDATE", "보낸 제목", null, null, List.of(change("NEW", "첫 변화", null, null, null))));

        mockMvc.perform(get(LIST + "/" + filled).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.title").value("첫 변화"))
                .andExpect(jsonPath("$.result.changes[0].text").value("첫 변화"));
        mockMvc.perform(get(LIST + "/" + kept).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.title").value("보낸 제목"));
    }

    // ---- 완료 기준 4: 관리자 저장·수정, 일반 사용자 거절 ----

    @Test
    @DisplayName("관리자가 수정하면 type·changes·appVersion·그림이 바뀌고, 빠진 옛 그림 파일만 커밋 뒤 지워진다")
    void 관리자는_변화와_그림을_수정한다() throws Exception {
        String keep = uploadImage(admin, image("keep.png", new byte[]{1}));
        String drop = uploadImage(admin, image("drop.jpg", new byte[]{2}));
        String dropDark = uploadImage(admin, image("drop-dark.jpg", new byte[]{3}));
        String fresh = uploadImage(admin, image("fresh.gif", new byte[]{4}));
        long id = createOk(body("UPDATE", null, null, "1.4.0", List.of(
                change("NEW", "남길 변화", null, keep, null),
                change("BETTER", "뺄 변화", null, drop, dropDark),
                change("FIXED", "그림 바꿀 변화", null, null, null))));

        mockMvc.perform(json(put(ADMIN + "/" + id), body("UPDATE", "1.4.1 업데이트", null, "1.4.1", List.of(
                        change("FIXED", "그림 바꿀 변화", "새 그림", fresh, null),
                        change("NEW", "남길 변화", null, keep, null))))
                        .header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.title").value("1.4.1 업데이트"))
                .andExpect(jsonPath("$.result.appVersion").value("1.4.1"))
                .andExpect(jsonPath("$.result.changes", hasSize(2)))
                .andExpect(jsonPath("$.result.changes[0].kind").value("FIXED"))
                .andExpect(jsonPath("$.result.changes[0].imageUrl").value(fresh))
                .andExpect(jsonPath("$.result.changes[1].imageUrl").value(keep));

        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.changes", hasSize(2)))
                .andExpect(jsonPath("$.result.changes[0].text").value("그림 바꿀 변화"))
                .andExpect(jsonPath("$.result.changes[0].note").value("새 그림"))
                .andExpect(jsonPath("$.result.changes[1].text").value("남길 변화"));
        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices[0].changeCount").value(2))
                .andExpect(jsonPath("$.result.notices[0].appVersion").value("1.4.1"));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notice_changes WHERE notice_id = ?", Long.class, id)).isEqualTo(2L);

        assertThat(fileOf(keep)).exists();
        assertThat(fileOf(fresh)).exists();
        assertThat(fileOf(drop)).doesNotExist();
        assertThat(fileOf(dropDark)).doesNotExist();
    }

    @Test
    @DisplayName("UPDATE 공지를 NOTICE로 바꾸면 변화가 모두 지워지고 changeCount 0이 된다")
    void 업데이트를_일반_공지로_바꾼다() throws Exception {
        long id = createOk(body("UPDATE", null, null, null, List.of(change("NEW", "변화", null, null, null))));

        mockMvc.perform(json(put(ADMIN + "/" + id), body("NOTICE", "점검 안내", "본문", null, List.of()))
                        .header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.type").value("NOTICE"))
                .andExpect(jsonPath("$.result.changes", hasSize(0)));
        mockMvc.perform(get(LIST).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.notices[0].type").value("NOTICE"))
                .andExpect(jsonPath("$.result.notices[0].changeCount").value(0));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notice_changes", Long.class)).isZero();
    }

    @Test
    @DisplayName("다른 공지가 아직 쓰는 그림은 수정으로 빠져도 파일을 지우지 않는다")
    void 다른_공지가_쓰는_그림은_지우지_않는다() throws Exception {
        String shared = uploadImage(admin, image("shared.png", new byte[]{7}));
        long first = createOk(body("UPDATE", null, null, null, List.of(change("NEW", "첫 공지", null, shared, null))));
        createOk(body("UPDATE", null, null, null, List.of(change("NEW", "둘째 공지", null, shared, null))));

        mockMvc.perform(json(put(ADMIN + "/" + first), body("UPDATE", null, null, null, List.of(change("NEW", "그림 뺌", null, null, null))))
                        .header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(true));

        assertThat(fileOf(shared)).exists();
    }

    @Test
    @DisplayName("일반 사용자의 그림 올리기·변화 포함 작성·수정은 NOTICE403-1이고 파일·DB는 그대로다")
    void 일반_사용자의_쓰기와_그림_올리기는_거절된다() throws Exception {
        long id = createOk(body("UPDATE", "원래 제목", null, null, List.of(change("NEW", "원래 변화", null, null, null))));
        long before = fileCount();

        mockMvc.perform(multipart(IMAGES).file(image("x.png", new byte[]{1})).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"))
                .andExpect(jsonPath("$.result").doesNotExist());
        assertThat(fileCount()).isEqualTo(before);

        Map<String, Object> request = body("UPDATE", "몰래", null, "9.9.9", List.of(change("NEW", "몰래 쓴 변화", null, null, null)));
        mockMvc.perform(json(post(ADMIN), request).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"));
        mockMvc.perform(json(put(ADMIN + "/" + id), request).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.code").value("NOTICE403-1"));

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM notices WHERE id = ?", String.class, id)).isEqualTo("원래 제목");
        assertThat(jdbcTemplate.queryForObject("SELECT app_version FROM notices WHERE id = ?", String.class, id)).isNull();
        assertThat(jdbcTemplate.queryForList("SELECT text FROM notice_changes", String.class)).containsExactly("원래 변화");
    }

    @Test
    @DisplayName("토큰 없이 그림 올리기·그림 주소 열기는 401 COMMON401, 로그인 사용자는 그림 주소로 같은 그림을 받는다")
    void 그림_주소는_토큰이_있어야_열린다() throws Exception {
        byte[] bytes = {(byte) 0x89, 'P', 'N', 'G', 1, 2};
        String url = uploadImage(admin, image("light.png", bytes));
        long before = fileCount();

        mockMvc.perform(multipart(IMAGES).file(image("x.png", new byte[]{1})))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        assertThat(fileCount()).isEqualTo(before);
        mockMvc.perform(get(url))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(get(url).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_PNG))
                .andExpect(content().bytes(bytes));
    }

    // ---- 완료 기준 5: kind·text·note 등 검증 ----

    @Test
    @DisplayName("kind·text·note·type·appVersion 검증 (없음 400-1, 모르는 값 400-5, 빈 값 400-2, 길이 초과 400-4)")
    void 변화_항목_검증() throws Exception {
        Map<String, Object> noKind = change("NEW", "변화", null, null, null);
        noKind.remove("kind");
        expectFailure(body("UPDATE", null, null, null, List.of(noKind)), "VALIDATION400-1");
        expectFailure(body("UPDATE", null, null, null, List.of(change("OTHER", "변화", null, null, null))), "VALIDATION400-5");
        expectFailure(body("UPDATE", null, null, null, List.of(change("new", "변화", null, null, null))), "VALIDATION400-5");
        expectFailure(body("UPDATE", null, null, null, List.of(change("NEW", "  ", null, null, null))), "VALIDATION400-2");
        expectFailure(body("UPDATE", null, null, null, List.of(change("NEW", "가".repeat(41), null, null, null))), "VALIDATION400-4");
        expectFailure(body("UPDATE", null, null, null, List.of(change("NEW", "변화", "가".repeat(41), null, null))), "VALIDATION400-4");
        expectFailure(body("EVENT", "제목", "본문", null, null), "VALIDATION400-5");
        expectFailure(body("UPDATE", null, null, "1".repeat(21), List.of(change("NEW", "변화", null, null, null))), "VALIDATION400-4");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isZero();

        // 한도 그대로(text 40자, note 40자, appVersion 20자)와 빈 note·빈 appVersion은 저장된다
        long max = createOk(body("UPDATE", null, null, "1".repeat(20), List.of(change("NEW", "가".repeat(40), "나".repeat(40), null, null))));
        long empty = createOk(body("UPDATE", null, null, "  ", List.of(change("BETTER", "변화", "  ", null, null))));

        mockMvc.perform(get(LIST + "/" + max).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.changes[0].text").value("가".repeat(40)))
                .andExpect(jsonPath("$.result.changes[0].note").value("나".repeat(40)))
                .andExpect(jsonPath("$.result.appVersion").value("1".repeat(20)));
        mockMvc.perform(get(LIST + "/" + empty).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.changes[0].note").value(nullValue()))
                .andExpect(jsonPath("$.result.appVersion").value(nullValue()));
    }

    @Test
    @DisplayName("UPDATE에 변화가 없으면 NOTICE400-2, NOTICE에 변화가 있으면 NOTICE400-3, 21개는 VALIDATION400-4, 20개는 저장")
    void 종류별_변화_개수_규칙() throws Exception {
        expectFailure(body("UPDATE", "제목", null, null, null), "NOTICE400-2");
        expectFailure(body("UPDATE", "제목", null, null, List.of()), "NOTICE400-2");
        expectFailure(body("NOTICE", "제목", "본문", null, List.of(change("NEW", "변화", null, null, null))), "NOTICE400-3");
        expectFailure(body(null, "제목", "본문", null, List.of(change("NEW", "변화", null, null, null))), "NOTICE400-3");

        List<Map<String, Object>> twentyOne = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            twentyOne.add(change("NEW", "변화 " + i, null, null, null));
        }
        expectFailure(body("UPDATE", null, null, null, twentyOne), "VALIDATION400-4");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isZero();

        long id = createOk(body("UPDATE", null, null, null, twentyOne.subList(0, 20)));
        mockMvc.perform(get(LIST + "/" + id).header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.result.changes", hasSize(20)))
                .andExpect(jsonPath("$.result.changes[19].text").value("변화 19"));
    }

    @Test
    @DisplayName("NOTICE의 빈 제목·빈 본문은 지금처럼 VALIDATION400-2와 같은 문구")
    void 일반_공지_빈_제목_본문() throws Exception {
        mockMvc.perform(json(post(ADMIN), body(null, " ", "본문", null, null)).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("VALIDATION400-2"))
                .andExpect(jsonPath("$.message").value("공지 제목을 입력해 주세요."));
        mockMvc.perform(json(post(ADMIN), body("NOTICE", "제목", null, null, null)).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("VALIDATION400-2"))
                .andExpect(jsonPath("$.message").value("공지 본문을 입력해 주세요."));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isZero();
    }

    @Test
    @DisplayName("서버가 올린 공지 그림이 아닌 주소는 NOTICE400-1이고 저장하지 않는다")
    void 그림_주소_검사() throws Exception {
        List<String> bad = List.of(
                "https://example.com/a.png",
                BASE_URL + "/" + UUID.randomUUID() + ".png",
                BASE_URL + "/map_" + UUID.randomUUID() + ".png",
                BASE_URL + "/notice_" + UUID.randomUUID() + ".png",
                BASE_URL + "/notice_../../secret.png",
                BASE_URL + "/notice_" + UUID.randomUUID() + ".png/../x.png");
        for (String url : bad) {
            expectFailure(body("UPDATE", null, null, null, List.of(change("NEW", "변화", null, url, null))), "NOTICE400-1");
            expectFailure(body("UPDATE", null, null, null, List.of(change("NEW", "변화", null, null, url))), "NOTICE400-1");
        }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM notices", Long.class)).isZero();
    }

    @Test
    @DisplayName("그림 형식 오류: 확장자 txt FILE400-5, 확장자 없음 FILE400-6, 파트 없음 FILE400-3")
    void 그림_형식_오류() throws Exception {
        mockMvc.perform(multipart(IMAGES).file(image("a.txt", new byte[]{1})).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("FILE400-5"));
        mockMvc.perform(multipart(IMAGES).file(image("noext", new byte[]{1})).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("FILE400-6"));
        mockMvc.perform(multipart(IMAGES).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.code").value("FILE400-3"));
        assertThat(fileCount()).isZero();
    }

    @Test
    @DisplayName("목록 쿼리 수는 공지·변화 수와 관계없이 같다 (changeCount 묶음 집계)")
    void 목록_쿼리_수는_공지_수와_무관하다() throws Exception {
        createOk(body("UPDATE", null, null, null, List.of(change("NEW", "a", null, null, null), change("FIXED", "b", null, null, null))));
        long one = queryCount(LIST);

        for (int i = 0; i < 4; i++) {
            createOk(body("UPDATE", null, null, null, List.of(
                    change("NEW", "a" + i, null, null, null), change("BETTER", "b" + i, null, null, null), change("FIXED", "c" + i, null, null, null))));
        }
        long five = queryCount(LIST);

        assertThat(one).isPositive();
        assertThat(five).isEqualTo(one);
    }

    // ---- 도움 함수 ----

    private long createOk(Map<String, Object> request) throws Exception {
        String body = mockMvc.perform(json(post(ADMIN), request).header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("result").get("noticeId").asLong();
    }

    private ResultActions expectFailure(Map<String, Object> request, String code) throws Exception {
        return mockMvc.perform(json(post(ADMIN), request).header("Authorization", bearer(admin)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value(code));
    }

    private String uploadImage(User user, MockMultipartFile file) throws Exception {
        String body = mockMvc.perform(multipart(IMAGES).file(file).header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.imageUrl", startsWith(BASE_URL + "/notice_")))
                .andReturn().getResponse().getContentAsString();
        JsonNode result = objectMapper.readTree(body).get("result");
        return result.get("imageUrl").asText();
    }

    private long queryCount(String uri) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        mockMvc.perform(get(uri).header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
        return statistics.getPrepareStatementCount();
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, Map<String, Object> body) throws Exception {
        return builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    private static Map<String, Object> body(String type, String title, String content, String appVersion,
                                            List<Map<String, Object>> changes) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type);
        body.put("title", title);
        body.put("content", content);
        body.put("appVersion", appVersion);
        body.put("changes", changes);
        return body;
    }

    private static Map<String, Object> change(String kind, String text, String note, String imageUrl, String imageDarkUrl) {
        Map<String, Object> change = new LinkedHashMap<>();
        change.put("kind", kind);
        change.put("text", text);
        change.put("note", note);
        change.put("imageUrl", imageUrl);
        change.put("imageDarkUrl", imageDarkUrl);
        return change;
    }

    private static MockMultipartFile image(String filename, byte[] bytes) {
        return new MockMultipartFile("image", filename, "image/png", bytes);
    }

    private static Path fileOf(String url) {
        return UPLOAD_DIR.resolve(url.substring(url.lastIndexOf('/') + 1));
    }

    private static long fileCount() throws IOException {
        try (Stream<Path> files = Files.list(UPLOAD_DIR)) {
            return files.count();
        }
    }

    private static void clearUploadDir() throws IOException {
        if (!Files.exists(UPLOAD_DIR)) {
            return;
        }
        try (Stream<Path> files = Files.list(UPLOAD_DIR)) {
            files.forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of(user.getRoleName().name())).getAccessToken();
    }

    private User saveUser(RoleType role) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        User user = userRepository.save(User.builder()
                .nickname("nu-" + suffix)
                .email("nu-" + suffix + "@test.local")
                .roleName(role)
                .build());
        userIds.add(user.getId());
        return user;
    }
}
