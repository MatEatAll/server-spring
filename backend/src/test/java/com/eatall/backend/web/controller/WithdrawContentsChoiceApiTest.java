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
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #227 탈퇴 2단계: DELETE /api/user/withdraw?contents=KEEP|DELETE 와 GET /api/user/me/content-counts.
 * 설계: #212 10-design.md §4-1~4-3, PL 결정 2026-12-29.
 * 탈퇴는 커밋 때 외래 키를 검사하고 사진 파일은 커밋 뒤 지우므로 클래스에 @Transactional을 두지 않는다.
 * 데이터는 실제로 커밋하고 @AfterEach에서 지운다. 리뷰 사진·지도 사진 폴더는 임시 폴더.
 */
@SpringBootTest(properties = {
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@AutoConfigureMockMvc
@DisplayName("탈퇴 때 리뷰·마커 남기기·지우기 선택과 내 글 개수 조회 (#227)")
class WithdrawContentsChoiceApiTest {

    private static final String WITHDRAW = "/api/user/withdraw";
    private static final String COUNTS = "/api/user/me/content-counts";
    private static final String REVIEW_BASE_URL = "/api/reviews/images";
    private static final Path REVIEW_DIR = createTempDir();

    @DynamicPropertySource
    static void 리뷰_사진_폴더(DynamicPropertyRegistry registry) {
        registry.add("file.review-upload.path", REVIEW_DIR::toString);
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("withdraw-contents-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // 임시 폴더를 CI 러너에 남기지 않는다(#212 QA 제안)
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

    // 리프레시 토큰 삭제는 외부 Redis 대신 가짜로 둔다. 롤백 테스트에서는 여기서 예외를 던져 탈퇴 트랜잭션을 실패시킨다
    @MockitoBean
    private RedisUtil redisUtil;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> mapIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long mapId : mapIds) {
            String reviewsOfMap = "SELECT r.id FROM review r JOIN marker m ON r.marker_id = m.id WHERE m.map_id = ?";
            jdbcTemplate.update("DELETE FROM review_picture WHERE review_id IN (" + reviewsOfMap + ")", mapId);
            jdbcTemplate.update("DELETE FROM review_category WHERE review_id IN (" + reviewsOfMap + ")", mapId);
            jdbcTemplate.update("DELETE FROM review WHERE marker_id IN (SELECT id FROM marker WHERE map_id = ?)", mapId);
            jdbcTemplate.update("DELETE FROM marker WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map_invitation WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map_participation WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map WHERE id = ?", mapId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // ---- 완료 기준 1: contents 없음·빈 값 = KEEP = 1단계와 같은 결과 (구버전 앱 호환) ----

    @Test
    @DisplayName("contents 없이 탈퇴(구버전 앱)하면 1단계처럼 리뷰·마커는 작성자 없이 남고 사진 파일도 남으며, 혼자 쓰던 지도만 지워진다")
    void 파라미터_없음은_KEEP() throws Exception {
        Fixture f = fixture();

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(f.leaver)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                // 성공 응답은 1단계와 똑같다(ApiResponse.onSuccess(SuccessStatus._OK) → result "_OK")
                .andExpect(jsonPath("$.result").value("_OK"));

        assertKept(f);
    }

    @ParameterizedTest(name = "contents=\"{0}\"")
    @ValueSource(strings = {"", "   ", "KEEP", "keep", " Keep "})
    @DisplayName("contents가 빈 값·공백·KEEP(대소문자·앞뒤 공백 무관)이면 KEEP으로 처리한다")
    void 빈값과_KEEP_표기는_KEEP(String contents) throws Exception {
        Fixture f = fixture();

        mockMvc.perform(withdrawRequest(f.leaver, contents))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertKept(f);
    }

    // ---- 완료 기준 2: contents=DELETE는 설계 §4-2 표대로 지운다 ----

    @ParameterizedTest(name = "contents=\"{0}\"")
    @ValueSource(strings = {"DELETE", "delete", " Delete "})
    @DisplayName("contents=DELETE면 내 리뷰(사진·태그 포함)를 모두 지우고, 다른 사람 리뷰가 없는 내 마커는 지우고, 있으면 작성자 없이 남기며, 혼자 쓰던 지도를 지운다")
    void DELETE는_내_리뷰와_빈_마커와_혼자_지도를_지운다(String contents) throws Exception {
        Fixture f = fixture();

        mockMvc.perform(withdrawRequest(f.leaver, contents))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                // 성공 응답은 1단계와 똑같다(ApiResponse.onSuccess(SuccessStatus._OK) → result "_OK")
                .andExpect(jsonPath("$.result").value("_OK"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();

        // 리뷰: 내 리뷰는 지운 마커 위 리뷰까지 모두 삭제, 사진·태그 행도 삭제
        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?, ?, ?)",
                f.reviewOnOnlyMine, f.reviewOnShared, f.reviewOnDeletedMarker, f.reviewOnOthersMarker)).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id IN (?, ?)", f.reviewOnOnlyMine, f.reviewOnShared)).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_category WHERE review_id = ?", f.reviewOnOnlyMine)).isZero();
        // 사진 파일은 커밋 뒤 삭제(내 리뷰 사진 + 혼자 지도 안 내 리뷰 사진)
        assertThat(Files.exists(f.myPictureFile)).isFalse();
        assertThat(Files.exists(f.mySharedPictureFile)).isFalse();
        assertThat(Files.exists(f.mySoloMapPictureFile)).isFalse();

        // 마커: 다른 사람 리뷰가 0개면 행 삭제(지운 마커·리뷰 없는 마커 포함), 있으면 작성자 없이 남김
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id IN (?, ?, ?)",
                f.markerOnlyMine, f.deletedMarkerOnlyMine, f.markerNoReview)).isZero();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.markerShared)).isOne();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.markerWithWithdrawnReview)).isOne();

        // 다른 사람 것은 그대로: 다른 사람 리뷰·사진 파일, 다른 사람 마커, 함께 쓰는 지도
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id = ?", f.othersReviewOnShared, f.other)).isOne();
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", f.othersReviewOnShared)).isOne();
        assertThat(Files.exists(f.othersPictureFile)).isTrue();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id IS NULL", f.withdrawnReview)).isOne();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id = ?", f.othersMarker, f.other)).isOne();
        assertThat(count("SELECT COUNT(*) FROM map WHERE id = ?", f.sharedMap)).isOne();
        assertThat(count("SELECT COUNT(*) FROM map WHERE id = ?", f.myMapWithMember)).isOne();

        // 혼자 쓰던 지도(역할 무관): 지도·마커·리뷰·초대 삭제 + 대표 사진 파일 삭제
        assertSoloMapsDeleted(f);
    }

    // ---- 완료 기준 3: 잘못된 값이면 탈퇴하지 않고 USER400-6, 아무것도 지우지 않음 ----

    @ParameterizedTest(name = "contents=\"{0}\"")
    @ValueSource(strings = {"REMOVE", "ALL", "keep1", "DELETE_ALL", "0", "KEEP,DELETE"})
    @DisplayName("contents가 KEEP·DELETE 밖의 값이면 HTTP 200 + USER400-6이고 회원·리뷰·마커·지도·파일이 하나도 바뀌지 않는다")
    void 잘못된_값은_USER400_6_무변경(String contents) throws Exception {
        Fixture f = fixture();

        mockMvc.perform(withdrawRequest(f.leaver, contents))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-6"))
                .andExpect(jsonPath("$.message").value("탈퇴 선택 값이 올바르지 않습니다. (KEEP, DELETE)"))
                .andExpect(jsonPath("$.result").doesNotExist());

        assertUntouched(f);
    }

    // ---- 완료 기준 5: 사진 파일 삭제는 커밋 뒤, 롤백이면 파일도 데이터도 그대로 ----

    @Test
    @DisplayName("contents=DELETE 탈퇴가 중간에 실패해 롤백되면 리뷰·마커·지도 행도 사진 파일도 그대로 남는다")
    void DELETE_탈퇴가_롤백되면_파일도_남는다() throws Exception {
        Fixture f = fixture();
        // 정리 뒤·회원 삭제 전에 부르는 리프레시 토큰 삭제에서 실패시킨다
        doThrow(new IllegalStateException("redis down")).when(redisUtil).delete(anyString());

        Throwable thrown = catchThrowable(() -> mockMvc.perform(withdrawRequest(f.leaver, "DELETE")));

        assertThat(thrown).isNotNull();
        assertUntouched(f);
    }

    // ---- 완료 기준 4: 내 글 개수 ----

    @Test
    @DisplayName("content-counts는 내가 쓴 리뷰 전부, 내가 등록한 마커 전부(지운 마커 포함), 나 혼자 참여한 지도 수(역할 무관)를 준다")
    void 내_글_개수() throws Exception {
        Fixture f = fixture();

        // 리뷰: 혼자 지도 1 + 함께 지도 4(지운 마커 위 포함) = 5
        // 마커: 혼자 지도 2(OWNER 지도 1, MEMBER로 남은 지도 1) + 함께 지도 5(지운 마커 포함) = 7
        // 혼자 지도: 내가 OWNER인 지도 1 + 소유자가 떠나 나만 MEMBER로 남은 지도 1 = 2 (다른 멤버가 있는 내 지도는 제외)
        mockMvc.perform(get(COUNTS).header("Authorization", bearer(f.leaver)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.reviewCount").value(5))
                .andExpect(jsonPath("$.result.markerCount").value(7))
                .andExpect(jsonPath("$.result.soloMapCount").value(2));

        // 다른 회원: 리뷰 1, 마커 1, 혼자 지도 0
        mockMvc.perform(get(COUNTS).header("Authorization", bearer(f.other)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.reviewCount").value(1))
                .andExpect(jsonPath("$.result.markerCount").value(1))
                .andExpect(jsonPath("$.result.soloMapCount").value(0));
    }

    @Test
    @DisplayName("아무것도 없는 회원의 content-counts는 모두 0이다")
    void 아무것도_없으면_0() throws Exception {
        Long lonely = inTx(() -> saveUser("lonely").getId());

        mockMvc.perform(get(COUNTS).header("Authorization", bearer(lonely)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.reviewCount").value(0))
                .andExpect(jsonPath("$.result.markerCount").value(0))
                .andExpect(jsonPath("$.result.soloMapCount").value(0));
    }

    @Test
    @DisplayName("content-counts는 로그인이 필요하다(토큰 없으면 401), 탈퇴한 회원의 남은 토큰이면 USER400-1")
    void 개수_조회_인증() throws Exception {
        mockMvc.perform(get(COUNTS)).andExpect(status().isUnauthorized());

        Long gone = inTx(() -> saveUser("gone").getId());
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", gone);
        mockMvc.perform(get(COUNTS).header("Authorization", bearer(gone)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("USER400-1"));
    }

    // ---- 단언 ----

    /** KEEP(1단계와 같은 결과): 리뷰·마커·사진 행·파일은 작성자 없이 그대로, 혼자 지도만 삭제 */
    private void assertKept(Fixture f) {
        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?, ?, ?) AND user_id IS NULL",
                f.reviewOnOnlyMine, f.reviewOnShared, f.reviewOnDeletedMarker, f.reviewOnOthersMarker)).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id IN (?, ?)", f.reviewOnOnlyMine, f.reviewOnShared)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM review_category WHERE review_id = ?", f.reviewOnOnlyMine)).isOne();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id IN (?, ?, ?, ?, ?) AND user_id IS NULL",
                f.markerOnlyMine, f.markerShared, f.deletedMarkerOnlyMine, f.markerNoReview, f.markerWithWithdrawnReview)).isEqualTo(5);
        assertThat(Files.exists(f.myPictureFile)).isTrue();
        assertThat(Files.exists(f.mySharedPictureFile)).isTrue();
        assertThat(Files.exists(f.othersPictureFile)).isTrue();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id = ?", f.othersReviewOnShared, f.other)).isOne();
        assertThat(count("SELECT COUNT(*) FROM map WHERE id IN (?, ?)", f.sharedMap, f.myMapWithMember)).isEqualTo(2);
        assertSoloMapsDeleted(f);
    }

    private void assertSoloMapsDeleted(Fixture f) {
        assertThat(count("SELECT COUNT(*) FROM map WHERE id IN (?, ?)", f.soloMap, f.orphanSoloMap)).isZero();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE map_id IN (?, ?)", f.soloMap, f.orphanSoloMap)).isZero();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", f.reviewInSoloMap)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_participation WHERE map_id IN (?, ?)", f.soloMap, f.orphanSoloMap)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_invitation WHERE map_id = ?", f.soloMap)).isZero();
        assertThat(Files.exists(f.soloMapThumbnailFile)).isFalse();
    }

    /** 잘못된 값·롤백: 처음 그대로 */
    private void assertUntouched(Fixture f) {
        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isOne();
        assertThat(count("SELECT COUNT(*) FROM review WHERE user_id = ?", f.leaver)).isEqualTo(5);
        assertThat(count("SELECT COUNT(*) FROM marker WHERE user_id = ?", f.leaver)).isEqualTo(7);
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id IN (?, ?, ?)",
                f.reviewOnOnlyMine, f.reviewOnShared, f.reviewInSoloMap)).isEqualTo(3);
        assertThat(count("SELECT COUNT(*) FROM review_category WHERE review_id = ?", f.reviewOnOnlyMine)).isOne();
        assertThat(count("SELECT COUNT(*) FROM map WHERE id IN (?, ?, ?, ?)",
                f.soloMap, f.orphanSoloMap, f.sharedMap, f.myMapWithMember)).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM map_participation WHERE user_id = ?", f.leaver)).isEqualTo(4);
        assertThat(count("SELECT COUNT(*) FROM map_invitation WHERE map_id = ?", f.soloMap)).isOne();
        assertThat(Files.exists(f.myPictureFile)).isTrue();
        assertThat(Files.exists(f.mySharedPictureFile)).isTrue();
        assertThat(Files.exists(f.mySoloMapPictureFile)).isTrue();
        assertThat(Files.exists(f.soloMapThumbnailFile)).isTrue();
        assertThat(Files.exists(f.othersPictureFile)).isTrue();
    }

    // ---- 준비 ----

    private record Fixture(Long leaver, Long other,
                           Long soloMap, Long orphanSoloMap, Long sharedMap, Long myMapWithMember,
                           Long markerOnlyMine, Long markerShared, Long deletedMarkerOnlyMine, Long markerNoReview,
                           Long markerWithWithdrawnReview, Long othersMarker,
                           Long reviewOnOnlyMine, Long reviewOnShared, Long reviewOnDeletedMarker, Long reviewOnOthersMarker,
                           Long reviewInSoloMap, Long othersReviewOnShared, Long withdrawnReview,
                           Path myPictureFile, Path mySharedPictureFile, Path mySoloMapPictureFile, Path othersPictureFile,
                           Path soloMapThumbnailFile) {
    }

    /**
     * 탈퇴자(leaver)와 다른 회원(other).
     * - soloMap: leaver 혼자(OWNER), 대표 사진 파일, 마커 1 + 리뷰 1(사진 파일), 다른 회원에게 보낸 초대 1
     * - orphanSoloMap: 참여 행이 leaver(MEMBER) 하나뿐(소유자가 떠난 지도), 마커 1
     * - sharedMap: other 소유 + leaver 멤버
     *   · markerOnlyMine: 내 리뷰(사진·태그)만 → DELETE면 지워짐
     *   · markerShared: 내 리뷰(사진) + other 리뷰(사진) → DELETE면 작성자 없이 남음
     *   · deletedMarkerOnlyMine: 지운 마커 + 내 리뷰만 → DELETE면 지워짐
     *   · markerNoReview: 리뷰 없음 → DELETE면 지워짐
     *   · markerWithWithdrawnReview: 예전 탈퇴자의 작성자 없는 리뷰 → 다른 사람 리뷰로 보고 남김
     *   · othersMarker: other 마커 + 내 리뷰 → 내 리뷰만 지워짐
     * - myMapWithMember: leaver 소유 + other 멤버 → 둘 다 남김
     */
    private Fixture fixture() {
        Path myPicture = writeFile(UUID.randomUUID() + ".jpg");
        Path mySharedPicture = writeFile(UUID.randomUUID() + ".jpg");
        Path mySoloPicture = writeFile(UUID.randomUUID() + ".jpg");
        Path othersPicture = writeFile(UUID.randomUUID() + ".jpg");
        Path thumbnail = writeFile("map_" + UUID.randomUUID() + ".jpg");

        return inTx(() -> {
            User leaver = saveUser("leaver");
            User other = saveUser("other");

            Map soloMap = saveMap("혼자 지도", thumbnail);
            participate(soloMap, leaver, MapRole.OWNER);
            Marker soloMarker = saveMarker(soloMap, leaver, "혼자 마커", false);
            Review inSolo = saveReview(soloMarker, leaver, mySoloPicture);
            entityManager.persist(com.eatall.backend.domain.mapping.MapInvitation.builder()
                    .map(soloMap).sender(leaver).receiver(other)
                    .status(com.eatall.backend.domain.enums.InvitationStatus.PENDING).build());

            Map orphanSolo = saveMap("주인 떠난 지도", null);
            participate(orphanSolo, leaver, MapRole.MEMBER);
            saveMarker(orphanSolo, leaver, "남은 마커", false);

            Map shared = saveMap("함께 지도", null);
            participate(shared, other, MapRole.OWNER);
            participate(shared, leaver, MapRole.MEMBER);
            Marker onlyMine = saveMarker(shared, leaver, "내 리뷰만", false);
            Review rOnlyMine = saveReview(onlyMine, leaver, myPicture);
            entityManager.persist(ReviewCategory.builder().review(rOnlyMine).tag(ReviewTag.GOOD_TASTE).build());
            Marker sharedMarker = saveMarker(shared, leaver, "같이 쓴 마커", false);
            Review rShared = saveReview(sharedMarker, leaver, mySharedPicture);
            Review othersOnShared = saveReview(sharedMarker, other, othersPicture);
            Marker deletedOnlyMine = saveMarker(shared, leaver, "지운 마커", true);
            Review rOnDeleted = saveReview(deletedOnlyMine, leaver, null);
            Marker noReview = saveMarker(shared, leaver, "리뷰 없는 마커", false);
            Marker withWithdrawn = saveMarker(shared, leaver, "탈퇴자 리뷰 마커", false);
            Review withdrawnReview = saveReview(withWithdrawn, null, null);
            Marker othersMarker = saveMarker(shared, other, "다른 회원 마커", false);
            Review rOnOthers = saveReview(othersMarker, leaver, null);

            Map myMapWithMember = saveMap("멤버 있는 내 지도", null);
            participate(myMapWithMember, leaver, MapRole.OWNER);
            participate(myMapWithMember, other, MapRole.MEMBER);

            return new Fixture(leaver.getId(), other.getId(),
                    soloMap.getId(), orphanSolo.getId(), shared.getId(), myMapWithMember.getId(),
                    onlyMine.getId(), sharedMarker.getId(), deletedOnlyMine.getId(), noReview.getId(),
                    withWithdrawn.getId(), othersMarker.getId(),
                    rOnlyMine.getId(), rShared.getId(), rOnDeleted.getId(), rOnOthers.getId(),
                    inSolo.getId(), othersOnShared.getId(), withdrawnReview.getId(),
                    myPicture, mySharedPicture, mySoloPicture, othersPicture, thumbnail);
        });
    }

    private MockHttpServletRequestBuilder withdrawRequest(Long userId, String contents) {
        return delete(WITHDRAW).param("contents", contents).header("Authorization", bearer(userId));
    }

    private Path writeFile(String name) {
        try {
            return Files.write(REVIEW_DIR.resolve(name), new byte[]{1, 2, 3});
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private <T> T inTx(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private String bearer(Long userId) {
        return "Bearer " + jwtTokenProvider.generateToken(userId, List.of("ROLE_USER")).getAccessToken();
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

    private Map saveMap(String title, Path thumbnail) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .thumbnailUrl(thumbnail == null ? null : REVIEW_BASE_URL + "/" + thumbnail.getFileName())
                .build();
        entityManager.persist(map);
        mapIds.add(map.getId());
        return map;
    }

    private void participate(Map map, User user, MapRole role) {
        entityManager.persist(MapParticipation.builder()
                .map(map).user(user).role(role)
                .authority(role == MapRole.OWNER ? MapAuthority.ALL : MapAuthority.EDIT).build());
    }

    private Marker saveMarker(Map map, User owner, String name, boolean deleted) {
        Marker marker = Marker.builder()
                .map(map)
                .user(owner)
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress("서울 중구 " + name)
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

    private Review saveReview(Marker marker, User writer, Path picture) {
        Review review = Review.builder()
                .marker(marker)
                .user(writer)
                .content("맛있어요")
                .liked(true)
                .disliked(false)
                .build();
        entityManager.persist(review);
        if (picture != null) {
            entityManager.persist(ReviewPicture.builder()
                    .review(review)
                    .picture(REVIEW_BASE_URL + "/" + picture.getFileName())
                    .build());
        }
        return review;
    }
}
