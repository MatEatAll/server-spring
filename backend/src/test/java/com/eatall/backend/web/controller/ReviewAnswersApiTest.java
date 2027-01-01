package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.config.redis.RedisUtil;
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
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.service.FcmService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #229 리뷰 선택형 답(answers) 저장·수정·조회, 글 없이 저장. 설계 10-design.md §5, PL 결정 2027-01-02.
 * 실제 DB(H2)·컨트롤러·예외 처리까지 거친다. 트랜잭션 롤백·외래 키·유일 제약을 실제로 보려고 클래스에 @Transactional을 두지 않고
 * 데이터를 커밋한 뒤 @AfterEach에서 지운다(WithdrawContentsChoiceApiTest와 같은 방식). 리뷰 사진 폴더는 임시 폴더.
 *
 * 등장인물: owner(지도 OWNER·ALL), writer(멤버 EDIT, 리뷰 작성자), other(멤버 EDIT), reader(멤버 READ).
 */
@SpringBootTest(properties = {
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("리뷰 선택형 답 저장·수정·조회, 글 없이 저장 (#229)")
class ReviewAnswersApiTest {

    private static final String REVIEWS = "/api/reviews";
    private static final String REVIEW_BASE_URL = "/api/reviews/images";
    private static final String NOTHING_MESSAGE = "리뷰 내용을 쓰거나 평가나 사진을 하나 이상 넣어 주세요.";
    private static final Path REVIEW_DIR = createTempDir();

    @DynamicPropertySource
    static void 리뷰_사진_폴더(DynamicPropertyRegistry registry) {
        registry.add("file.review-upload.path", REVIEW_DIR::toString);
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("review-answers-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @AfterAll
    static void 임시_폴더_삭제() throws IOException {
        try (Stream<Path> files = Files.list(REVIEW_DIR)) {
            for (Path file : files.toList()) {
                Files.deleteIfExists(file);
            }
        }
        Files.deleteIfExists(REVIEW_DIR);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private MarkerRepository markerRepository;

    @MockitoBean
    private FcmService fcmService;
    @MockitoBean
    private RedisUtil redisUtil;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> mapIds = new ArrayList<>();

    private User owner;
    private User writer;
    private User other;
    private User reader;
    private Map map;
    private Marker marker;

    @BeforeEach
    void setUp() {
        inTx(() -> {
            owner = saveUser("owner");
            writer = saveUser("writer");
            other = saveUser("other");
            reader = saveUser("reader");
            map = saveMap("답 지도");
            participate(map, owner, MapRole.OWNER, MapAuthority.ALL);
            participate(map, writer, MapRole.MEMBER, MapAuthority.EDIT);
            participate(map, other, MapRole.MEMBER, MapAuthority.EDIT);
            participate(map, reader, MapRole.MEMBER, MapAuthority.READ);
            marker = saveMarker(map, owner, "답 식당");
            return null;
        });
    }

    @AfterEach
    void cleanUp() {
        for (Long mapId : mapIds) {
            String reviewsOfMap = "SELECT r.id FROM review r JOIN marker m ON r.marker_id = m.id WHERE m.map_id = ?";
            jdbcTemplate.update("DELETE FROM review_answer WHERE review_id IN (" + reviewsOfMap + ")", mapId);
            jdbcTemplate.update("DELETE FROM review_picture WHERE review_id IN (" + reviewsOfMap + ")", mapId);
            jdbcTemplate.update("DELETE FROM review_category WHERE review_id IN (" + reviewsOfMap + ")", mapId);
            jdbcTemplate.update("DELETE FROM review WHERE marker_id IN (SELECT id FROM marker WHERE map_id = ?)", mapId);
            jdbcTemplate.update("DELETE FROM marker WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map_participation WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map WHERE id = ?", mapId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // ================= 완료 기준 1: 저장·응답 =================

    @Nested
    @DisplayName("완료 기준 1: answers 저장과 모든 응답의 answers")
    class 저장과_응답 {

        @Test
        @DisplayName("등록(multipart)에 answers를 보내면 같은 리뷰에 저장되고 응답 answers는 표 순서(EAT_WAY → PARKING → TASTE)다")
        void 등록_multipart_답_저장_응답() throws Exception {
            String body = reviewJson("맛있어요", "[" + a("TASTE", "GOOD") + "," + a("PARKING", "YES") + "," + a("EAT_WAY", "VISIT") + "]");

            JsonNode result = ok(create(writer, body));

            assertThat(answersOf(result)).containsExactly("EAT_WAY:VISIT", "PARKING:YES", "TASTE:GOOD");
            long reviewId = result.get("reviewId").asLong();
            assertThat(storedAnswers(reviewId)).containsExactly("EAT_WAY:VISIT", "PARKING:YES", "TASTE:GOOD");
            assertThat(result.get("content").asText()).isEqualTo("맛있어요");
        }

        @Test
        @DisplayName("수정(JSON)에 배열을 보내면 그 내용으로 바뀐다: 같은 질문은 같은 행의 답만 바뀌고(행 id 유지), 빠진 질문은 지워지고, 새 질문은 더해진다")
        void 수정_JSON_답_교체() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES", "ATMOSPHERE", "GOOD");
            long parkingRowId = answerRowId(reviewId, "PARKING");

            JsonNode result = ok(updateJson(writer, reviewId,
                    reviewUpdateJson("새 글", "[" + a("VOICE", "LOUD") + "," + a("PARKING", "NO") + "]")));

            assertThat(answersOf(result)).containsExactly("PARKING:NO", "VOICE:LOUD");
            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:NO", "VOICE:LOUD");
            assertThat(answerRowId(reviewId, "PARKING")).isEqualTo(parkingRowId);
        }

        @Test
        @DisplayName("수정(multipart)에 새 사진과 answers를 함께 보내면 둘 다 반영된다")
        void 수정_multipart_답_교체_사진과_함께() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");

            JsonNode result = ok(updateMultipart(writer, reviewId,
                    reviewUpdateJson("새 글", "[" + a("LIGHTING", "SOFT") + "]"), image("new.jpg")));

            assertThat(answersOf(result)).containsExactly("LIGHTING:SOFT");
            assertThat(result.get("imageUrls")).hasSize(1);
            assertThat(storedAnswers(reviewId)).containsExactly("LIGHTING:SOFT");
        }

        @Test
        @DisplayName("단건·마커별 목록·내 리뷰 조회에 answers가 들어간다(작성자 본인)")
        void 조회_세곳에_answers() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "AMOUNT", "LARGE", "EAT_WAY", "DELIVERY");

            assertThat(answersOf(ok(getAs(writer, REVIEWS + "/" + reviewId))))
                    .containsExactly("EAT_WAY:DELIVERY", "AMOUNT:LARGE");
            JsonNode markerReviews = ok(getAs(writer, REVIEWS + "/marker/" + marker.getId()));
            assertThat(answersOf(markerReviews.get("reviews").get(0))).containsExactly("EAT_WAY:DELIVERY", "AMOUNT:LARGE");
            JsonNode mine = ok(getAs(writer, REVIEWS + "/my"));
            assertThat(answersOf(mine.get(0))).containsExactly("EAT_WAY:DELIVERY", "AMOUNT:LARGE");
        }

        @Test
        @DisplayName("답이 없는 예전 리뷰는 모든 조회에서 answers가 []다(null 아님)")
        void 답_없는_옛_리뷰는_빈_배열() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "예전 리뷰");

            JsonNode single = ok(getAs(other, REVIEWS + "/" + reviewId));
            assertThat(single.get("answers").isArray()).isTrue();
            assertThat(single.get("answers")).isEmpty();
            JsonNode list = ok(getAs(writer, REVIEWS + "/marker/" + marker.getId()));
            assertThat(list.get("reviews").get(0).get("answers").isArray()).isTrue();
            assertThat(list.get("reviews").get(0).get("answers")).isEmpty();
            assertThat(ok(getAs(writer, REVIEWS + "/my")).get(0).get("answers")).isEmpty();
        }

        @Test
        @DisplayName("등록 중 답 저장 뒤에 오류가 나면 리뷰와 답 모두 저장되지 않는다(같은 트랜잭션)")
        void 등록_중_실패하면_답도_없음() throws Exception {
            doThrow(new IllegalStateException("알림 실패 가정"))
                    .when(fcmService).sendToMapMembers(any(), anyLong(), anyLong(), anyString(), anyString(), anyLong(), any());

            // 처리되지 않은 예외라 MockMvc가 예외를 그대로 던진다(Spring 기본 500 경로)
            catchThrowable(() -> create(writer, reviewJson("글", "[" + a("PARKING", "YES") + "]")));

            assertThat(count("SELECT COUNT(*) FROM review WHERE marker_id = ?", marker.getId())).isZero();
            assertThat(count("SELECT COUNT(*) FROM review_answer a JOIN review r ON a.review_id = r.id WHERE r.marker_id = ?",
                    marker.getId())).isZero();
        }
    }

    // ================= 완료 기준 2: 목록 밖 값·중복 =================

    @Nested
    @DisplayName("완료 기준 2: 목록에 없는 질문·답, 같은 질문 중복")
    class 잘못된_값 {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"question\":\"FOO\",\"answer\":\"YES\"}",
                "{\"question\":\"\",\"answer\":\"YES\"}",
                "{\"question\":null,\"answer\":\"YES\"}",
                "{\"answer\":\"YES\"}",
                "null"
        })
        @DisplayName("모르는 질문(빈 값·null·원소 null 포함)은 HTTP 200 + REVIEW400-3이고 리뷰·답·사진이 하나도 저장되지 않는다")
        void 모르는_질문_REVIEW400_3(String element) throws Exception {
            fail(create(writer, reviewJson("글", "[" + a("PARKING", "YES") + "," + element + "]"), image("a.jpg")),
                    "REVIEW400-3");
            assertNoReviewSaved();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "{\"question\":\"PARKING\",\"answer\":\"MAYBE\"}",
                "{\"question\":\"PARKING\",\"answer\":null}",
                "{\"question\":\"TASTE\",\"answer\":\"\"}",
                "{\"question\":\"SEAT\",\"answer\":\"GOOD\"}"
        })
        @DisplayName("질문은 맞고 답이 그 질문의 목록에 없으면 REVIEW400-4이고 아무것도 저장되지 않는다")
        void 맞지_않는_답_REVIEW400_4(String element) throws Exception {
            fail(create(writer, reviewJson("글", "[" + element + "]")), "REVIEW400-4");
            assertNoReviewSaved();
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"PARKING", "parking", " Parking "})
        @DisplayName("같은 질문이 두 번이면(대소문자·공백을 맞춘 뒤 비교) REVIEW400-5이고 아무것도 저장되지 않는다")
        void 중복_REVIEW400_5(String second) throws Exception {
            fail(create(writer, reviewJson("글", "[" + a("PARKING", "YES") + "," + a(second, "NO") + "]")), "REVIEW400-5");
            assertNoReviewSaved();
        }

        @Test
        @DisplayName("여러 오류가 섞이면 배열 앞에서부터 처음 걸린 것 하나만 돌려준다")
        void 앞에서부터_첫_오류() throws Exception {
            fail(create(writer, reviewJson("글", "[" + a("PARKING", "MAYBE") + "," + a("FOO", "X") + "]")), "REVIEW400-4");
        }

        @Test
        @DisplayName("수정에서 잘못된 답이 오면 글·추천·사진·태그·답이 하나도 바뀌지 않는다")
        void 수정_실패면_모두_그대로() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");

            fail(updateJson(writer, reviewId, reviewUpdateJson("바뀐 글", "[" + a("PARKING", "MAYBE") + "]")), "REVIEW400-4");

            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES");
            assertThat(jdbcTemplate.queryForObject("SELECT content FROM review WHERE id = ?", String.class, reviewId))
                    .isEqualTo("원래 글");
        }

        @Test
        @DisplayName("목록에서 빠진 질문·답도 그 리뷰에 이미 저장된 것과 같으면 수정에서 허용하고, 다르면 거절한다")
        void 목록에서_빠진_저장값은_수정에서_허용() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "OLDQ", "X", "PARKING", "OLD");

            JsonNode result = ok(updateJson(writer, reviewId,
                    reviewUpdateJson("글", "[" + a("oldq", " x ") + "," + a("PARKING", "OLD") + "," + a("VOICE", "QUIET") + "]")));
            // 응답 순서: 목록 안 질문은 표 순서(PARKING, VOICE), 목록 밖 옛 질문은 그 뒤
            assertThat(answersOf(result)).containsExactly("PARKING:OLD", "VOICE:QUIET", "OLDQ:X");

            fail(updateJson(writer, reviewId, reviewUpdateJson("글", "[" + a("OLDQ", "Y") + "]")), "REVIEW400-3");
            fail(updateJson(writer, reviewId, reviewUpdateJson("글", "[" + a("PARKING", "MAYBE") + "]")), "REVIEW400-4");
            assertThat(storedAnswers(reviewId)).containsExactly("OLDQ:X", "PARKING:OLD", "VOICE:QUIET");
        }

        @Test
        @DisplayName("다른 리뷰에 저장된 옛 값은 허용 근거가 되지 않는다")
        void 다른_리뷰의_옛_값은_허용_안함() throws Exception {
            saveReviewWithAnswers(writer, "다른 리뷰", "OLDQ", "X");
            long reviewId = saveReviewWithAnswers(writer, "이 리뷰");

            fail(updateJson(writer, reviewId, reviewUpdateJson("글", "[" + a("OLDQ", "X") + "]")), "REVIEW400-3");
        }

        @Test
        @DisplayName("질문·답은 앞뒤 공백을 빼고 대문자로 맞춰 받고, 맞춘 값(대문자)으로 저장·응답한다")
        void 대소문자_공백_맞춤_저장() throws Exception {
            JsonNode result = ok(create(writer, reviewJson("글", "[" + a(" parking ", "yes ") + "]")));

            assertThat(answersOf(result)).containsExactly("PARKING:YES");
            assertThat(storedAnswers(result.get("reviewId").asLong())).containsExactly("PARKING:YES");
        }

        @Test
        @DisplayName("남의 리뷰에 잘못된 답을 보내도 먼저 REVIEW400-1(작성자 아님)이 난다")
        void 남의_리뷰는_먼저_REVIEW400_1() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES");

            fail(updateJson(other, reviewId, reviewUpdateJson("글", "[" + a("FOO", "X") + "]")), "REVIEW400-1");
            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES");
        }
    }

    // ================= 완료 기준 3: 수정 때 없음·null·[]·배열 =================

    @Nested
    @DisplayName("완료 기준 3: 수정 answers 없음·null은 유지, []는 삭제")
    class 수정_구분 {

        @ParameterizedTest(name = "multipart={0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("answers 키가 없으면(구버전 앱) 저장된 답을 그대로 둔다")
        void 키_없음_유지(boolean multipart) throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES", "OLDQ", "X");

            JsonNode result = ok(update(multipart, writer, reviewId,
                    "{\"content\":\"새 글\",\"liked\":true,\"disliked\":false,\"tags\":[],\"imageUrls\":[]}"));

            assertThat(answersOf(result)).containsExactly("PARKING:YES", "OLDQ:X");
            assertThat(storedAnswers(reviewId)).containsExactly("OLDQ:X", "PARKING:YES");
        }

        @ParameterizedTest(name = "multipart={0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("answers가 null이면 저장된 답을 그대로 둔다(목록 밖 옛 답이 있어도 검사하지 않는다)")
        void null_유지(boolean multipart) throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES", "OLDQ", "X");

            ok(update(multipart, writer, reviewId, reviewUpdateJson("새 글", "null")));

            assertThat(storedAnswers(reviewId)).containsExactly("OLDQ:X", "PARKING:YES");
        }

        @ParameterizedTest(name = "multipart={0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("answers가 []이면 저장된 답을 모두 지운다")
        void 빈배열_삭제(boolean multipart) throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES", "TASTE", "GOOD");

            JsonNode result = ok(update(multipart, writer, reviewId, reviewUpdateJson("새 글", "[]")));

            assertThat(result.get("answers")).isEmpty();
            assertThat(storedAnswers(reviewId)).isEmpty();
        }

        @Test
        @DisplayName("같은 질문의 답만 바꾸는 수정을 연달아 해도 유일 제약에 걸리지 않는다")
        void 같은_질문_연달아_교체() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES");

            ok(updateJson(writer, reviewId, reviewUpdateJson("글", "[" + a("PARKING", "NO") + "]")));
            ok(updateJson(writer, reviewId, reviewUpdateJson("글", "[" + a("PARKING", "YES") + "," + a("SEAT", "BAR") + "]")));

            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES", "SEAT:BAR");
        }
    }

    // ================= 완료 기준 4: 글 없이 저장 =================

    @Nested
    @DisplayName("완료 기준 4: 답·사진이 있으면 글 없이 저장, 모두 없으면 VALIDATION400-2")
    class 글_없이_저장 {

        @ParameterizedTest(name = "review={0}")
        @ValueSource(strings = {
                "{\"markerId\":%d,\"answers\":[{\"question\":\"PARKING\",\"answer\":\"YES\"}]}",
                "{\"markerId\":%d,\"content\":\"\",\"answers\":[{\"question\":\"PARKING\",\"answer\":\"YES\"}]}",
                "{\"markerId\":%d,\"content\":null,\"answers\":[{\"question\":\"TASTE\",\"answer\":\"BAD\"}]}"
        })
        @DisplayName("답이 있으면 content가 없거나 비어도 등록되고, 응답 content는 \"\", liked·disliked 미전송은 false로 저장된다")
        void 답만_있으면_글없이_등록(String template) throws Exception {
            JsonNode result = ok(create(writer, String.format(template, marker.getId())));

            assertThat(result.get("content").isTextual()).isTrue();
            assertThat(result.get("content").asText()).isEmpty();
            assertThat(result.get("liked").asBoolean()).isFalse();
            assertThat(result.get("disliked").asBoolean()).isFalse();
            long reviewId = result.get("reviewId").asLong();
            assertThat(jdbcTemplate.queryForObject("SELECT content FROM review WHERE id = ?", String.class, reviewId)).isEmpty();
            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND liked = FALSE AND disliked = FALSE", reviewId)).isOne();
        }

        @Test
        @DisplayName("공백뿐인 글은 '글 없음'으로 보지만 답이 있으면 받은 그대로 저장한다")
        void 공백_글은_그대로_저장() throws Exception {
            JsonNode result = ok(create(writer, reviewJson("   ", "[" + a("PARKING", "YES") + "]")));

            assertThat(result.get("content").asText()).isEqualTo("   ");
        }

        @Test
        @DisplayName("사진만 있으면 글·답 없이 등록된다")
        void 사진만_있으면_글없이_등록() throws Exception {
            JsonNode result = ok(create(writer, "{\"markerId\":" + marker.getId() + "}", image("only.jpg")));

            assertThat(result.get("content").asText()).isEmpty();
            assertThat(result.get("imageUrls")).hasSize(1);
            assertThat(result.get("answers")).isEmpty();
        }

        @ParameterizedTest(name = "review={0}")
        @ValueSource(strings = {
                "{\"markerId\":%d}",
                "{\"markerId\":%d,\"content\":\"  \",\"answers\":[]}",
                "{\"markerId\":%d,\"content\":\"\",\"answers\":[{\"question\":\"EAT_WAY\",\"answer\":\"VISIT\"},{\"question\":\"SEAT\",\"answer\":\"BAR\"}]}",
                "{\"markerId\":%d,\"answers\":[{\"question\":\"SEAT\",\"answer\":\"FLOOR\"}],\"liked\":true}"
        })
        @DisplayName("글·답·사진이 모두 없거나 EAT_WAY·SEAT만 있으면 등록은 HTTP 200 + VALIDATION400-2이고 저장되지 않는다")
        void 모두_없으면_등록_거절(String template) throws Exception {
            fail(create(writer, String.format(template, marker.getId())), "VALIDATION400-2")
                    .andExpect(jsonPath("$.message").value(NOTHING_MESSAGE));
            assertNoReviewSaved();
        }

        @Test
        @DisplayName("수정 뒤 상태로 판정: 저장된 답을 유지하면 빈 글로 수정된다")
        void 수정_저장답_유지면_빈글_통과() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");

            JsonNode result = ok(updateJson(writer, reviewId, "{\"content\":\"\",\"imageUrls\":[]}"));

            assertThat(result.get("content").asText()).isEmpty();
            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES");
        }

        @ParameterizedTest(name = "multipart={0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("수정 뒤 상태로 판정: 답을 []로 지우고 사진도 모두 빼고 글도 비우면 VALIDATION400-2이고 아무것도 바뀌지 않는다")
        void 수정_모두_비우면_거절(boolean multipart) throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");
            addPicture(reviewId, "keep.jpg");

            fail(update(multipart, writer, reviewId, "{\"content\":\"\",\"answers\":[],\"imageUrls\":[]}"), "VALIDATION400-2")
                    .andExpect(jsonPath("$.message").value(NOTHING_MESSAGE));

            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES");
            assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", reviewId)).isOne();
        }

        @Test
        @DisplayName("수정 뒤 상태로 판정: 남긴 기존 사진이 있으면 답이 없어도 빈 글로 수정된다")
        void 수정_사진_남기면_빈글_통과() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글");
            addPicture(reviewId, "keep.jpg");

            JsonNode result = ok(updateJson(writer, reviewId,
                    "{\"content\":\"\",\"imageUrls\":[\"" + REVIEW_BASE_URL + "/keep.jpg\"]}"));

            assertThat(result.get("content").asText()).isEmpty();
            assertThat(result.get("imageUrls")).hasSize(1);
        }

        @Test
        @DisplayName("수정 뒤 상태로 판정: 새 사진(multipart)만 있어도 빈 글로 수정된다")
        void 수정_새사진이면_빈글_통과() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글");

            JsonNode result = ok(updateMultipart(writer, reviewId, "{\"content\":\"\"}", image("n.jpg")));

            assertThat(result.get("imageUrls")).hasSize(1);
        }

        @Test
        @DisplayName("수정 뒤 상태로 판정: 남은 답이 EAT_WAY·SEAT뿐이면 빈 글 수정은 VALIDATION400-2")
        void 수정_EAT_WAY_SEAT만이면_거절() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "EAT_WAY", "VISIT", "SEAT", "BAR");

            fail(updateJson(writer, reviewId, "{\"content\":\"\"}"), "VALIDATION400-2");
        }

        @Test
        @DisplayName("수정에서 content·liked·disliked를 빼면 content \"\", liked·disliked false로 저장된다(전에는 liked 없음이 500)")
        void 수정_기본값() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");

            JsonNode result = ok(updateJson(writer, reviewId, "{}"));

            assertThat(result.get("content").asText()).isEmpty();
            assertThat(result.get("liked").asBoolean()).isFalse();
            assertThat(result.get("disliked").asBoolean()).isFalse();
            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND content = '' AND liked = FALSE AND disliked = FALSE",
                    reviewId)).isOne();
        }
    }

    // ================= 완료 기준 5: TASTE·SERVICE 본인 전용 =================

    @Nested
    @DisplayName("완료 기준 5: TASTE·SERVICE는 작성자 본인 응답에만")
    class 본인_전용 {

        private static final String FULL = "[{\"question\":\"TASTE\",\"answer\":\"BAD\"},{\"question\":\"SERVICE\",\"answer\":\"GOOD\"},"
                + "{\"question\":\"PARKING\",\"answer\":\"YES\"}]";

        @Test
        @DisplayName("작성자는 등록·수정·단건·마커별·내 리뷰 응답 모두에서 TASTE·SERVICE를 받는다")
        void 작성자는_TASTE_SERVICE를_본다() throws Exception {
            JsonNode created = ok(create(writer, reviewJson("글", FULL)));
            assertThat(answersOf(created)).containsExactly("PARKING:YES", "SERVICE:GOOD", "TASTE:BAD");
            long reviewId = created.get("reviewId").asLong();

            JsonNode updated = ok(updateJson(writer, reviewId, reviewUpdateJson("글", FULL)));
            assertThat(answersOf(updated)).containsExactly("PARKING:YES", "SERVICE:GOOD", "TASTE:BAD");

            assertThat(answersOf(ok(getAs(writer, REVIEWS + "/" + reviewId)))).containsExactly("PARKING:YES", "SERVICE:GOOD", "TASTE:BAD");
            assertThat(answersOf(ok(getAs(writer, REVIEWS + "/marker/" + marker.getId())).get("reviews").get(0)))
                    .containsExactly("PARKING:YES", "SERVICE:GOOD", "TASTE:BAD");
            assertThat(answersOf(ok(getAs(writer, REVIEWS + "/my")).get(0))).containsExactly("PARKING:YES", "SERVICE:GOOD", "TASTE:BAD");
        }

        @Test
        @DisplayName("다른 멤버와 지도 주인(OWNER·ALL)의 단건·마커별 응답에서는 TASTE·SERVICE가 빠지고 다른 답은 보인다")
        void 다른_사람은_TASTE_SERVICE가_빠진다() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "TASTE", "BAD", "SERVICE", "GOOD", "PARKING", "YES");

            for (User viewer : List.of(other, owner, reader)) {
                assertThat(answersOf(ok(getAs(viewer, REVIEWS + "/" + reviewId)))).containsExactly("PARKING:YES");
                assertThat(answersOf(ok(getAs(viewer, REVIEWS + "/marker/" + marker.getId())).get("reviews").get(0)))
                        .containsExactly("PARKING:YES");
            }
        }

        @Test
        @DisplayName("작성자가 탈퇴(남기기)한 리뷰의 TASTE·SERVICE는 아무에게도 안 나간다(행은 남는다)")
        void 탈퇴한_작성자_리뷰는_아무도_못본다() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "TASTE", "BAD", "PARKING", "YES");
            jdbcTemplate.update("UPDATE review SET user_id = NULL WHERE id = ?", reviewId);

            assertThat(answersOf(ok(getAs(owner, REVIEWS + "/" + reviewId)))).containsExactly("PARKING:YES");
            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES", "TASTE:BAD");
        }
    }

    // ================= 완료 기준 6: 삭제·탈퇴·기존 규칙 =================

    @Nested
    @DisplayName("완료 기준 6: 리뷰 삭제·지도 삭제·탈퇴와 기존 규칙")
    class 삭제와_기존_규칙 {

        @Test
        @DisplayName("리뷰를 지우면 그 리뷰의 답도 지워진다")
        void 리뷰_삭제하면_답도_삭제() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES", "TASTE", "GOOD");

            ok(mockMvc.perform(delete(REVIEWS + "/" + reviewId).header("Authorization", bearer(writer))));

            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", reviewId)).isZero();
            assertThat(storedAnswers(reviewId)).isEmpty();
        }

        @Test
        @DisplayName("지도를 지우면 그 지도 리뷰의 답도 지워진다")
        void 지도_삭제하면_답도_삭제() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES");

            ok(mockMvc.perform(delete("/api/map/" + map.getId()).header("Authorization", bearer(owner))));

            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", reviewId)).isZero();
            assertThat(storedAnswers(reviewId)).isEmpty();
        }

        @Test
        @DisplayName("관리자 마커 내리기와 같은 마커 엔티티 삭제로도 리뷰의 답이 함께 지워진다")
        void 마커_삭제로_답도_삭제() {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES");

            inTx(() -> {
                markerRepository.delete(markerRepository.findById(marker.getId()).orElseThrow());
                return null;
            });

            assertThat(storedAnswers(reviewId)).isEmpty();
        }

        @Test
        @DisplayName("탈퇴 '남기기'(KEEP)면 답이 작성자 없는 리뷰와 함께 그대로 남는다")
        void 탈퇴_KEEP이면_답이_남는다() throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "글", "PARKING", "YES", "TASTE", "GOOD");

            ok(mockMvc.perform(delete("/api/user/withdraw").param("contents", "KEEP").header("Authorization", bearer(writer))));

            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id IS NULL", reviewId)).isOne();
            assertThat(storedAnswers(reviewId)).containsExactly("PARKING:YES", "TASTE:GOOD");
            assertThat(answersOf(ok(getAs(other, REVIEWS + "/" + reviewId)))).containsExactly("PARKING:YES");
        }

        @Test
        @DisplayName("탈퇴 '모두 지우기'(DELETE)면 탈퇴가 성공하고 내 리뷰의 답도 지워진다(다른 사람 리뷰의 답은 남는다)")
        void 탈퇴_DELETE이면_답도_삭제() throws Exception {
            long mine = saveReviewWithAnswers(writer, "내 글", "PARKING", "YES", "TASTE", "GOOD");
            long others = saveReviewWithAnswers(other, "남의 글", "PARKING", "NO");

            ok(mockMvc.perform(delete("/api/user/withdraw").param("contents", "DELETE").header("Authorization", bearer(writer))));

            assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", writer.getId())).isZero();
            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", mine)).isZero();
            assertThat(storedAnswers(mine)).isEmpty();
            assertThat(storedAnswers(others)).containsExactly("PARKING:NO");
        }

        @Test
        @DisplayName("탈퇴 때 혼자 쓰던 지도가 지워지면 그 지도 리뷰의 답도 지워진다")
        void 탈퇴_혼자지도_답도_삭제() throws Exception {
            User loner = inTx(() -> saveUser("loner"));
            long soloReviewId = inTx(() -> {
                Map solo = saveMap("혼자 지도");
                participate(solo, loner, MapRole.OWNER, MapAuthority.ALL);
                Marker soloMarker = saveMarker(solo, loner, "혼자 식당");
                return persistReview(soloMarker, loner, "글").getId();
            });
            insertAnswers(soloReviewId, "PARKING", "YES");

            ok(mockMvc.perform(delete("/api/user/withdraw").header("Authorization", bearer(loner))));

            assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", soloReviewId)).isZero();
            assertThat(storedAnswers(soloReviewId)).isEmpty();
        }

        @Test
        @DisplayName("READ 멤버는 answers가 있어도 지금처럼 MAP400-2이고 아무것도 저장되지 않는다")
        void READ_멤버_쓰기_거절() throws Exception {
            fail(create(reader, reviewJson("글", "[" + a("PARKING", "YES") + "]")), "MAP400-2");
            assertNoReviewSaved();
        }

        @Test
        @DisplayName("기존 필드(추천·비추천·태그·사진)는 answers와 함께 그대로 저장·응답된다")
        void 기존_필드_그대로() throws Exception {
            JsonNode result = ok(create(writer,
                    "{\"markerId\":" + marker.getId() + ",\"content\":\"글\",\"liked\":true,\"disliked\":false,"
                            + "\"tags\":[\"9\",\"GOOD_HYGIENE\"],\"answers\":[" + a("PARKING", "YES") + "]}",
                    image("t.jpg")));

            assertThat(result.get("liked").asBoolean()).isTrue();
            assertThat(result.get("tags").toString()).isEqualTo("[\"GOOD_TASTE\",\"GOOD_HYGIENE\"]");
            assertThat(result.get("imageUrls")).hasSize(1);
            assertThat(answersOf(result)).containsExactly("PARKING:YES");
        }
    }

    // ================= 서버의 JSON 모르는 키 처리 (설계 §1 추정 확인) =================

    @Nested
    @DisplayName("서버는 리뷰 요청 JSON의 모르는 키를 거절한다(HTTP 400, ApiResponse 형식 아님)")
    class 모르는_키 {

        @Test
        @DisplayName("answers 원소에 question·answer 말고 다른 키(label)가 있으면 등록은 HTTP 400이고 저장되지 않는다")
        void 원소의_모르는_키는_400() throws Exception {
            create(writer, reviewJson("글", "[{\"question\":\"PARKING\",\"answer\":\"YES\",\"label\":\"주차\"}]"))
                    .andExpect(status().isBadRequest());
            assertNoReviewSaved();
        }

        @Test
        @DisplayName("리뷰 등록 review 파트에 모르는 키가 있으면 HTTP 400(그래서 이 기능 배포 전 서버에 answers를 보내면 400)")
        void 등록_모르는_키는_400() throws Exception {
            create(writer, "{\"markerId\":" + marker.getId() + ",\"content\":\"글\",\"answersV2\":[]}")
                    .andExpect(status().isBadRequest());
            assertNoReviewSaved();
        }

        @ParameterizedTest(name = "multipart={0}")
        @ValueSource(booleans = {false, true})
        @DisplayName("리뷰 수정 본문에 모르는 키가 있으면 HTTP 400이고 바뀌지 않는다")
        void 수정_모르는_키는_400(boolean multipart) throws Exception {
            long reviewId = saveReviewWithAnswers(writer, "원래 글", "PARKING", "YES");

            update(multipart, writer, reviewId, "{\"content\":\"새 글\",\"unknownKey\":1}")
                    .andExpect(status().isBadRequest());
            assertThat(jdbcTemplate.queryForObject("SELECT content FROM review WHERE id = ?", String.class, reviewId))
                    .isEqualTo("원래 글");
        }
    }

    // ================= 도우미 =================

    private static String a(String question, String answer) {
        return "{\"question\":\"" + question + "\",\"answer\":\"" + answer + "\"}";
    }

    private String reviewJson(String content, String answers) {
        return "{\"markerId\":" + marker.getId() + ",\"content\":\"" + content + "\",\"liked\":true,\"disliked\":false,"
                + "\"answers\":" + answers + "}";
    }

    private static String reviewUpdateJson(String content, String answers) {
        return "{\"content\":\"" + content + "\",\"liked\":true,\"disliked\":false,\"tags\":[],\"imageUrls\":[],"
                + "\"answers\":" + answers + "}";
    }

    private ResultActions create(User user, String reviewJson, MockMultipartFile... images) throws Exception {
        MockMultipartHttpServletRequestBuilder builder = multipart(REVIEWS);
        builder.file(new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE,
                reviewJson.getBytes(StandardCharsets.UTF_8)));
        for (MockMultipartFile image : images) {
            builder.file(image);
        }
        return mockMvc.perform(builder.header("Authorization", bearer(user)));
    }

    private ResultActions update(boolean multipart, User user, long reviewId, String json) throws Exception {
        return multipart ? updateMultipart(user, reviewId, json) : updateJson(user, reviewId, json);
    }

    private ResultActions updateJson(User user, long reviewId, String json) throws Exception {
        return mockMvc.perform(put(REVIEWS + "/" + reviewId)
                .header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private ResultActions updateMultipart(User user, long reviewId, String json, MockMultipartFile... images) throws Exception {
        MockMultipartHttpServletRequestBuilder builder = multipart(REVIEWS + "/" + reviewId);
        builder.file(new MockMultipartFile("review", "", MediaType.APPLICATION_JSON_VALUE, json.getBytes(StandardCharsets.UTF_8)));
        for (MockMultipartFile image : images) {
            builder.file(image);
        }
        builder.with(request -> {
            request.setMethod("PUT");
            return request;
        });
        return mockMvc.perform(builder.header("Authorization", bearer(user)));
    }

    private ResultActions getAs(User user, String path) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", bearer(user)));
    }

    private JsonNode ok(ResultActions actions) throws Exception {
        MvcResult result = actions
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8)).get("result");
    }

    private ResultActions fail(ResultActions actions, String code) throws Exception {
        return actions
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.result").doesNotExist());
    }

    private static List<String> answersOf(JsonNode review) {
        JsonNode answers = review.get("answers");
        assertThat(answers).as("answers 키").isNotNull();
        assertThat(answers.isArray()).as("answers는 배열").isTrue();
        List<String> values = new ArrayList<>();
        answers.forEach(node -> values.add(node.get("question").asText() + ":" + node.get("answer").asText()));
        return values;
    }

    /** DB에 저장된 답 "질문:답"을 질문 이름 순으로 */
    private List<String> storedAnswers(long reviewId) {
        return jdbcTemplate.queryForList(
                "SELECT question || ':' || answer FROM review_answer WHERE review_id = ? ORDER BY question", String.class, reviewId);
    }

    private long answerRowId(long reviewId, String question) {
        return jdbcTemplate.queryForObject("SELECT id FROM review_answer WHERE review_id = ? AND question = ?",
                Long.class, reviewId, question);
    }

    private void assertNoReviewSaved() {
        assertThat(count("SELECT COUNT(*) FROM review WHERE marker_id = ?", marker.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_answer a JOIN review r ON a.review_id = r.id WHERE r.marker_id = ?",
                marker.getId())).isZero();
    }

    /** 리뷰를 바로 DB에 만들고, 질문·답 쌍을 review_answer에 JDBC로 넣는다(목록 밖 옛 값도 넣을 수 있게) */
    private long saveReviewWithAnswers(User author, String content, String... pairs) {
        long reviewId = inTx(() -> persistReview(entityManager.find(Marker.class, marker.getId()),
                entityManager.find(User.class, author.getId()), content).getId());
        insertAnswers(reviewId, pairs);
        return reviewId;
    }

    private void insertAnswers(long reviewId, String... pairs) {
        for (int i = 0; i < pairs.length; i += 2) {
            jdbcTemplate.update("INSERT INTO review_answer (review_id, question, answer, created_at, updated_at) "
                    + "VALUES (?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)", reviewId, pairs[i], pairs[i + 1]);
        }
    }

    private void addPicture(long reviewId, String filename) {
        inTx(() -> {
            entityManager.persist(ReviewPicture.builder()
                    .review(entityManager.find(Review.class, reviewId))
                    .picture(REVIEW_BASE_URL + "/" + filename)
                    .build());
            return null;
        });
    }

    private Review persistReview(Marker target, User author, String content) {
        Review review = Review.builder()
                .marker(target)
                .user(author)
                .content(content)
                .liked(true)
                .disliked(false)
                .build();
        entityManager.persist(review);
        return review;
    }

    private MockMultipartFile image(String name) {
        return new MockMultipartFile("images", name, "image/jpeg", new byte[]{1, 2, 3});
    }

    private <T> T inTx(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private User saveUser(String name) {
        User user = User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build();
        entityManager.persist(user);
        userIds.add(user.getId());
        return user;
    }

    private Map saveMap(String title) {
        Map created = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        entityManager.persist(created);
        mapIds.add(created.getId());
        return created;
    }

    private void participate(Map target, User user, MapRole role, MapAuthority authority) {
        entityManager.persist(MapParticipation.builder()
                .map(target).user(user).role(role).authority(authority).build());
    }

    private Marker saveMarker(Map target, User creator, String name) {
        Marker created = Marker.builder()
                .map(target)
                .user(creator)
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress("서울 중구 " + name + " " + suffix)
                .mapX(1L)
                .mapY(1L)
                .isDeleted(false)
                .build();
        entityManager.persist(created);
        return created;
    }
}
