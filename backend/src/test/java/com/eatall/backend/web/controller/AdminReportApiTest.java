package com.eatall.backend.web.controller;

import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ReportAction;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.service.MapService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 신고 (세 번째 PR) — 관리자 신고 목록 GET /api/admin/reports, 처리 POST /api/admin/reports/{reportId}/resolve.
 * /api/admin/** 는 Security에서 로그인만 보므로 서비스의 관리자 확인(REPORT403-1)을 두 API 모두 고정한다.
 * 내리기(PL 결정 M1): 리뷰·마커는 삭제, 지도는 제목·설명·사진만 가림, 사용자는 프로필 사진만 기본 그림.
 * 파일이 커밋 뒤 지워지는지는 단위 테스트(신고_내리기_파일_테스트)가 본다(이 클래스는 롤백되어 커밋이 없음).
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
@DisplayName("관리자 신고 목록·처리 API (#204)")
class AdminReportApiTest extends ReportApiTestSupport {

    // ===== 관리자 확인 =====

    @Test
    @DisplayName("일반 사용자는 목록·처리 모두 REPORT403-1이고 신고는 그대로다. 토큰이 없으면 401 COMMON401")
    void 일반_사용자는_목록_처리_모두_REPORT403_1() throws Exception {
        User user = saveUser("user");
        User target = saveUser("target");
        Long reportId = reportOk(user, "USER", target.getId(), "SPAM");

        perform(get(ADMIN_REPORTS), user)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT403-1"))
                .andExpect(jsonPath("$.message").value("관리자만 신고를 조회·처리할 수 있습니다."));
        resolve(user, reportId, "{\"action\":\"DISMISS\"}")
                .andExpect(jsonPath("$.code").value("REPORT403-1"));
        // 없는 신고 번호여도 관리자 확인이 먼저다(신고 존재 여부를 알려 주지 않음)
        resolve(user, 999_999_999L, "{\"action\":\"DISMISS\"}")
                .andExpect(jsonPath("$.code").value("REPORT403-1"));
        assertThat(reportRow(reportId).getStatus()).isEqualTo(ReportStatus.PENDING);

        mockMvc.perform(get(ADMIN_REPORTS)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
        mockMvc.perform(post(ADMIN_REPORTS + "/" + reportId + "/resolve").contentType("application/json")
                        .content("{\"action\":\"DISMISS\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("앞 테스트가 SecurityContextHolder에 남긴 인증이 있어도, 정리 뒤 토큰 없는 요청은 401 COMMON401")
    void 남은_인증이_있어도_토큰_없으면_401() throws Exception {
        // 전체 실행에서 Mockito 단위 테스트(채팅_테스트 등)가 지우지 않고 남긴 인증을 흉내 낸다
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("1", "", List.of()));
        clearLeftoverAuthentication();

        mockMvc.perform(get(ADMIN_REPORTS)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    @DisplayName("토큰 권한이 ROLE_ADMIN이어도 DB 역할이 USER면 REPORT403-1")
    void 토큰만_관리자면_거절() throws Exception {
        User user = saveUser("user");
        sync();
        String token = jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_ADMIN")).getAccessToken();

        mockMvc.perform(get(ADMIN_REPORTS).header("Authorization", "Bearer " + token))
                .andExpect(jsonPath("$.code").value("REPORT403-1"));
    }

    // ===== 목록 =====

    @Test
    @DisplayName("목록 기본: PENDING만, 신고 시각 최신순, page·size·totalElements, 항목 필드(신고자·스냅숏·대상 존재·대기 수)")
    void 목록_기본_PENDING_최신순_항목() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User a = saveUser("a");
        User b = saveUser("b");
        User target = saveUser("target");
        User other = saveUser("other");
        Long older = reportOk(a, "USER", target.getId(), "SPAM");
        Long newer = reportOk(b, "USER", target.getId(), "ABUSE");
        Long dismissed = reportOk(a, "USER", other.getId(), "OTHER");
        resolve(admin, dismissed, "{\"action\":\"DISMISS\"}").andExpect(jsonPath("$.isSuccess").value(true));
        setReportedAt(older, LocalDateTime.of(2026, 12, 1, 10, 0, 0));
        setReportedAt(newer, LocalDateTime.of(2026, 12, 2, 10, 0, 0));

        perform(get(ADMIN_REPORTS), admin)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.reports", hasSize(2)))
                .andExpect(jsonPath("$.result.page").value(0))
                .andExpect(jsonPath("$.result.size").value(20))
                .andExpect(jsonPath("$.result.totalElements").value(2))
                .andExpect(jsonPath("$.result.hasNext").value(false))
                .andExpect(jsonPath("$.result.reports[0].reportId").value(newer))
                .andExpect(jsonPath("$.result.reports[0].targetType").value("USER"))
                .andExpect(jsonPath("$.result.reports[0].targetId").value(target.getId()))
                .andExpect(jsonPath("$.result.reports[0].reason").value("ABUSE"))
                .andExpect(jsonPath("$.result.reports[0].status").value("PENDING"))
                .andExpect(jsonPath("$.result.reports[0].reporterId").value(b.getId()))
                .andExpect(jsonPath("$.result.reports[0].reporterNickname").value(b.getNickname()))
                .andExpect(jsonPath("$.result.reports[0].reportedAt").value("2026-12-02T10:00:00"))
                .andExpect(jsonPath("$.result.reports[0].targetUserId").value(target.getId()))
                .andExpect(jsonPath("$.result.reports[0].targetSnapshot.nickname").value(target.getNickname()))
                .andExpect(jsonPath("$.result.reports[0].targetExists").value(true))
                .andExpect(jsonPath("$.result.reports[0].pendingReportCountForTarget").value(2))
                .andExpect(jsonPath("$.result.reports[0].action").value(nullValue()))
                .andExpect(jsonPath("$.result.reports[0].processedAt").value(nullValue()))
                .andExpect(jsonPath("$.result.reports[1].reportId").value(older));
    }

    @Test
    @DisplayName("목록 필터: status=ALL은 전체, DISMISSED만, targetType=MARKER만, page·size 나누기, 대소문자 무관")
    void 목록_상태_종류_필터_페이지() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        sync();
        Long userReport = reportOk(me, "USER", owner.getId(), "SPAM");
        Long markerReport = reportOk(me, "MARKER", marker.getId(), "SPAM");
        Long mapReport = reportOk(me, "MAP", map.getId(), "SPAM");
        resolve(admin, mapReport, "{\"action\":\"DISMISS\"}").andExpect(jsonPath("$.isSuccess").value(true));
        setReportedAt(userReport, LocalDateTime.of(2026, 12, 1, 10, 0, 0));
        setReportedAt(markerReport, LocalDateTime.of(2026, 12, 2, 10, 0, 0));
        setReportedAt(mapReport, LocalDateTime.of(2026, 12, 3, 10, 0, 0));

        perform(get(ADMIN_REPORTS).param("status", "all"), admin)
                .andExpect(jsonPath("$.result.totalElements").value(3))
                .andExpect(jsonPath("$.result.reports[0].reportId").value(mapReport))
                .andExpect(jsonPath("$.result.reports[0].status").value("DISMISSED"))
                .andExpect(jsonPath("$.result.reports[0].action").value("DISMISS"))
                .andExpect(jsonPath("$.result.reports[0].processedBy").value(admin.getId()))
                .andExpect(jsonPath("$.result.reports[0].processedAt").isNotEmpty())
                .andExpect(jsonPath("$.result.reports[0].pendingReportCountForTarget").value(0));
        perform(get(ADMIN_REPORTS).param("status", "DISMISSED"), admin)
                .andExpect(jsonPath("$.result.reports", hasSize(1)))
                .andExpect(jsonPath("$.result.reports[0].reportId").value(mapReport));
        perform(get(ADMIN_REPORTS).param("targetType", "marker"), admin)
                .andExpect(jsonPath("$.result.reports", hasSize(1)))
                .andExpect(jsonPath("$.result.reports[0].reportId").value(markerReport))
                .andExpect(jsonPath("$.result.reports[0].targetSnapshot.name").value("가게"));
        perform(get(ADMIN_REPORTS).param("page", "0").param("size", "1"), admin)
                .andExpect(jsonPath("$.result.reports", hasSize(1)))
                .andExpect(jsonPath("$.result.reports[0].reportId").value(markerReport))
                .andExpect(jsonPath("$.result.totalElements").value(2))
                .andExpect(jsonPath("$.result.totalPages").value(2))
                .andExpect(jsonPath("$.result.hasNext").value(true));
        perform(get(ADMIN_REPORTS).param("page", "1").param("size", "1"), admin)
                .andExpect(jsonPath("$.result.reports[0].reportId").value(userReport))
                .andExpect(jsonPath("$.result.hasNext").value(false));
        // size는 1~100으로 자르고 음수 page는 0
        perform(get(ADMIN_REPORTS).param("page", "-3").param("size", "1000"), admin)
                .andExpect(jsonPath("$.result.page").value(0))
                .andExpect(jsonPath("$.result.size").value(100));
    }

    @Test
    @DisplayName("목록의 없는 status·targetType 값은 REPORT400-1")
    void 목록_잘못된_필터_REPORT400_1() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);

        perform(get(ADMIN_REPORTS).param("status", "DONE"), admin)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT400-1"));
        perform(get(ADMIN_REPORTS).param("targetType", "COMMENT"), admin)
                .andExpect(jsonPath("$.code").value("REPORT400-1"));
    }

    @Test
    @DisplayName("신고자가 탈퇴해 비어 있으면 reporterId null, reporterNickname '존재하지 않는 회원입니다'. 대상이 지워졌으면 targetExists false")
    void 목록_신고자_없음_대상_없음() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        Review review = saveReview(marker, owner, "리뷰");
        sync();
        Long reportId = reportOk(me, "REVIEW", review.getId(), "SPAM");
        entityManager.createNativeQuery("UPDATE report SET reporter_id = NULL WHERE id = :id")
                .setParameter("id", reportId).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM review_category WHERE review_id = :id")
                .setParameter("id", review.getId()).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM review WHERE id = :id")
                .setParameter("id", review.getId()).executeUpdate();
        sync();

        perform(get(ADMIN_REPORTS), admin)
                .andExpect(jsonPath("$.result.reports[0].reportId").value(reportId))
                .andExpect(jsonPath("$.result.reports[0].reporterId").value(nullValue()))
                .andExpect(jsonPath("$.result.reports[0].reporterNickname").value(UserConstant.WITHDRAWN_USER_NICKNAME))
                .andExpect(jsonPath("$.result.reports[0].targetExists").value(false))
                .andExpect(jsonPath("$.result.reports[0].targetSnapshot.content").value("리뷰"));
    }

    // ===== 처리: 리뷰 =====

    @Test
    @DisplayName("리뷰 REMOVE: 리뷰·태그·사진 행을 지우고 같은 대상의 대기 신고를 모두 RESOLVED로 닫는다. 다른 대상 신고는 그대로")
    void 리뷰_REMOVE_삭제_같은_대상_대기신고_모두_닫힘() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User a = saveUser("a");
        User b = saveUser("b");
        Map map = saveMap("지도", owner);
        join(map, a);
        join(map, b);
        Marker marker = saveMarker(map, owner, "가게");
        Review bad = saveReview(marker, owner, "나쁜 리뷰", "/api/reviews/images/bad.jpg");
        Review fine = saveReview(marker, owner, "괜찮은 리뷰");
        sync();
        Long first = reportOk(a, "REVIEW", bad.getId(), "ABUSE");
        Long second = reportOk(b, "REVIEW", bad.getId(), "SPAM");
        Long untouched = reportOk(a, "REVIEW", fine.getId(), "SPAM");

        resolve(admin, first, "{\"action\":\"REMOVE\",\"memo\":\"  욕설  \"}")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.reportId").value(first))
                .andExpect(jsonPath("$.result.status").value("RESOLVED"))
                .andExpect(jsonPath("$.result.action").value("REMOVE"))
                .andExpect(jsonPath("$.result.closedReportCount").value(2))
                .andExpect(jsonPath("$.result.targetFound").value(true));
        sync();

        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", bad.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", bad.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_category WHERE review_id = ?", bad.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", fine.getId())).isOne();
        for (Long closed : List.of(first, second)) {
            Report row = reportRow(closed);
            assertThat(row.getStatus()).isEqualTo(ReportStatus.RESOLVED);
            assertThat(row.getAction()).isEqualTo(ReportAction.REMOVE);
            assertThat(row.getProcessedBy()).isEqualTo(admin.getId());
            assertThat(row.getProcessedAt()).isNotNull();
            assertThat(row.getAdminMemo()).isEqualTo("욕설");
        }
        assertThat(reportRow(untouched).getStatus()).isEqualTo(ReportStatus.PENDING);
        // 앱 쪽에서도 사라진다(리뷰 상세 = 없음)
        perform(get("/api/reviews/" + bad.getId()), a)
                .andExpect(jsonPath("$.code").value("REVIEW400-1"));
    }

    @Test
    @DisplayName("리뷰 REMOVE_PICTURES: 지정한 사진만 지우고 글은 남긴다. 사진 목록을 안 주면 그 리뷰 사진 전부")
    void 리뷰_REMOVE_PICTURES_지정사진만_또는_전부() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        Review one = saveReview(marker, owner, "사진 셋", "/api/reviews/images/a.jpg", "/api/reviews/images/b.jpg", "/api/reviews/images/c.jpg");
        Review two = saveReview(marker, owner, "사진 둘", "/api/reviews/images/d.jpg", "/api/reviews/images/e.jpg");
        sync();
        Long r1 = reportOk(me, "REVIEW", one.getId(), "SEXUAL");
        Long r2 = reportOk(me, "REVIEW", two.getId(), "SEXUAL");

        resolve(admin, r1, "{\"action\":\"REMOVE_PICTURES\",\"pictureUrls\":[\"https://host/api/reviews/images/b.jpg\",\"/api/reviews/images/zzz.jpg\"]}")
                .andExpect(jsonPath("$.result.status").value("RESOLVED"))
                .andExpect(jsonPath("$.result.action").value("REMOVE_PICTURES"))
                .andExpect(jsonPath("$.result.removedPictureCount").value(1));
        resolve(admin, r2, "{\"action\":\"REMOVE_PICTURES\"}")
                .andExpect(jsonPath("$.result.removedPictureCount").value(2));
        sync();

        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?)", one.getId(), two.getId())).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", one.getId())).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ? AND picture LIKE '%b.jpg'", one.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", two.getId())).isZero();
    }

    // ===== 처리: 마커 =====

    @Test
    @DisplayName("마커 REMOVE: 마커를 하드 삭제하고 그 마커의 리뷰(다른 멤버 것 포함)·사진도 지운다. 삭제된 마커 목록에도 안 나온다")
    void 마커_REMOVE_하드삭제_리뷰도_삭제() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "광고가게");
        Review r1 = saveReview(marker, owner, "리뷰1", "/api/reviews/images/m1.jpg");
        Review r2 = saveReview(marker, me, "리뷰2");
        Marker keep = saveMarker(map, owner, "다른가게");
        sync();
        Long reportId = reportOk(me, "MARKER", marker.getId(), "SPAM");

        resolve(admin, reportId, "{\"action\":\"REMOVE\"}")
                .andExpect(jsonPath("$.result.status").value("RESOLVED"))
                .andExpect(jsonPath("$.result.targetFound").value(true));
        sync();

        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ?", marker.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?)", r1.getId(), r2.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM review_picture WHERE review_id = ?", r1.getId())).isZero();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ?", keep.getId())).isOne();
        perform(get("/api/markers/deleted"), owner)
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result", hasSize(0)));
    }

    @Test
    @DisplayName("지운(soft delete) 마커도 REMOVE로 하드 삭제한다(복구되지 않게)")
    void 지운_마커도_REMOVE로_하드삭제() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        saveReview(marker, owner, "리뷰");
        sync();
        Long reportId = reportOk(me, "MARKER", marker.getId(), "SPAM");
        entityManager.createNativeQuery("UPDATE marker SET is_deleted = TRUE, deleted_at = CURRENT_TIMESTAMP WHERE id = :id")
                .setParameter("id", marker.getId()).executeUpdate();
        sync();

        resolve(admin, reportId, "{\"action\":\"REMOVE\"}")
                .andExpect(jsonPath("$.result.targetFound").value(true));
        sync();

        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ?", marker.getId())).isZero();
    }

    @Test
    @DisplayName("마커 REMOVE_PICTURES·사용자 REMOVE는 REPORT400-5, 신고는 그대로 대기")
    void 쓸수없는_조치_REPORT400_5() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        sync();
        Long markerReport = reportOk(me, "MARKER", marker.getId(), "SPAM");
        Long userReport = reportOk(me, "USER", owner.getId(), "SPAM");

        resolve(admin, markerReport, "{\"action\":\"REMOVE_PICTURES\"}")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT400-5"))
                .andExpect(jsonPath("$.message").value("이 신고 대상에는 쓸 수 없는 조치입니다."));
        resolve(admin, userReport, "{\"action\":\"REMOVE\"}")
                .andExpect(jsonPath("$.code").value("REPORT400-5"));

        assertThat(reportRow(markerReport).getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(reportRow(userReport).getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ?", marker.getId())).isOne();
    }

    // ===== 처리: 지도 =====

    @Test
    @DisplayName("지도 REMOVE: 제목은 '운영 정책에 따라 가려진 지도', 설명은 빈 값, 대표 사진 삭제. 멤버·마커는 그대로")
    void 지도_REMOVE_제목설명_가림_사진삭제_멤버유지() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("나쁜 지도", owner);
        map.updateThumbnailUrl("/api/reviews/images/map_x.jpg");
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        sync();
        Long reportId = reportOk(me, "MAP", map.getId(), "SEXUAL");

        resolve(admin, reportId, "{\"action\":\"REMOVE\"}")
                .andExpect(jsonPath("$.result.status").value("RESOLVED"));
        sync();

        Map hidden = entityManager.find(Map.class, map.getId());
        assertThat(hidden.getTitle()).isEqualTo(MapService.MODERATED_MAP_TITLE).isEqualTo("운영 정책에 따라 가려진 지도");
        assertThat(hidden.getDescription()).isEmpty();
        assertThat(hidden.getThumbnailUrl()).isNull();
        assertThat(count("SELECT COUNT(*) FROM map_participation WHERE map_id = ?", map.getId())).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ?", marker.getId())).isOne();
    }

    @Test
    @DisplayName("지도 REMOVE_PICTURES: 대표 사진만 지우고 제목·설명은 그대로")
    void 지도_REMOVE_PICTURES_사진만() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        map.updateThumbnailUrl("/api/reviews/images/map_y.jpg");
        sync();
        Long reportId = reportOk(me, "MAP", map.getId(), "SEXUAL");

        resolve(admin, reportId, "{\"action\":\"REMOVE_PICTURES\"}")
                .andExpect(jsonPath("$.result.removedPictureCount").value(1));
        sync();

        Map after = entityManager.find(Map.class, map.getId());
        assertThat(after.getTitle()).isEqualTo("지도");
        assertThat(after.getDescription()).isEqualTo("지도 설명");
        assertThat(after.getThumbnailUrl()).isNull();
    }

    // ===== 처리: 사용자 =====

    @Test
    @DisplayName("사용자 REMOVE_PICTURES: 프로필 사진을 기본 그림(CAT, 업로드 주소 null)으로 바꾼다. 닉네임은 그대로")
    void 사용자_REMOVE_PICTURES_기본그림() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User bad = saveUserWithUploadedProfile("bad", "/api/users/profile-images/p.jpg");
        User me = saveUser("me");
        sync();
        Long reportId = reportOk(me, "USER", bad.getId(), "SEXUAL");

        resolve(admin, reportId, "{\"action\":\"REMOVE_PICTURES\"}")
                .andExpect(jsonPath("$.result.status").value("RESOLVED"))
                .andExpect(jsonPath("$.result.removedPictureCount").value(1));
        sync();

        User after = entityManager.find(User.class, bad.getId());
        assertThat(after.getProfileImage()).isNull();
        assertThat(after.getCustomImageType()).isEqualTo(ImageType.CAT);
        assertThat(after.getNickname()).isEqualTo(bad.getNickname());
    }

    // ===== 처리: 기각·오류·멱등 =====

    @Test
    @DisplayName("DISMISS: 대상은 그대로 두고 같은 대상 대기 신고를 모두 DISMISSED로 닫는다")
    void DISMISS는_DISMISSED_대상_그대로() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User a = saveUser("a");
        User b = saveUser("b");
        Map map = saveMap("지도", owner);
        join(map, a);
        join(map, b);
        Marker marker = saveMarker(map, owner, "가게");
        Review review = saveReview(marker, owner, "평범한 리뷰");
        sync();
        Long first = reportOk(a, "REVIEW", review.getId(), "SPAM");
        Long second = reportOk(b, "REVIEW", review.getId(), "SPAM");

        resolve(admin, second, "{\"action\":\"dismiss\"}")
                .andExpect(jsonPath("$.result.status").value("DISMISSED"))
                .andExpect(jsonPath("$.result.action").value("DISMISS"))
                .andExpect(jsonPath("$.result.closedReportCount").value(2))
                .andExpect(jsonPath("$.result.removedPictureCount").value(nullValue()));
        sync();

        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", review.getId())).isOne();
        assertThat(reportRow(first).getStatus()).isEqualTo(ReportStatus.DISMISSED);
        assertThat(reportRow(first).getAdminMemo()).isNull();
    }

    @Test
    @DisplayName("이미 처리된 신고를 다시 처리하면 REPORT400-4, 없는 신고는 REPORT404-2")
    void 처리된_신고_재처리_REPORT400_4_없는_신고_REPORT404_2() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User me = saveUser("me");
        User target = saveUser("target");
        Long reportId = reportOk(me, "USER", target.getId(), "SPAM");
        resolve(admin, reportId, "{\"action\":\"DISMISS\"}").andExpect(jsonPath("$.isSuccess").value(true));
        sync();

        resolve(admin, reportId, "{\"action\":\"REMOVE_PICTURES\"}")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT400-4"))
                .andExpect(jsonPath("$.message").value("이미 처리된 신고입니다."));
        resolve(admin, 999_999_999L, "{\"action\":\"DISMISS\"}")
                .andExpect(jsonPath("$.code").value("REPORT404-2"));
    }

    @Test
    @DisplayName("조치가 없으면 VALIDATION400-1, 없는 조치면 REPORT400-1, 메모 500자 초과 VALIDATION400-4")
    void 조치_검증() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User me = saveUser("me");
        User target = saveUser("target");
        Long reportId = reportOk(me, "USER", target.getId(), "SPAM");

        resolve(admin, reportId, "{}").andExpect(jsonPath("$.code").value("VALIDATION400-1"));
        resolve(admin, reportId, "{\"action\":\"BAN\"}").andExpect(jsonPath("$.code").value("REPORT400-1"));
        resolve(admin, reportId, "{\"action\":\"DISMISS\",\"memo\":\"" + "가".repeat(501) + "\"}")
                .andExpect(jsonPath("$.code").value("VALIDATION400-4"));
        assertThat(reportRow(reportId).getStatus()).isEqualTo(ReportStatus.PENDING);
    }

    @Test
    @DisplayName("대상이 이미 없으면(작성자가 지움 등) 내리기 없이 RESOLVED로 닫고 targetFound false")
    void 대상이_이미_없으면_RESOLVED만() throws Exception {
        User admin = saveUser("admin", RoleType.ROLE_ADMIN);
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        Review review = saveReview(marker, owner, "곧 지울 리뷰");
        sync();
        Long reportId = reportOk(me, "REVIEW", review.getId(), "SPAM");
        entityManager.createNativeQuery("DELETE FROM review_category WHERE review_id = :id")
                .setParameter("id", review.getId()).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM review WHERE id = :id")
                .setParameter("id", review.getId()).executeUpdate();
        sync();

        resolve(admin, reportId, "{\"action\":\"REMOVE\"}")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.status").value("RESOLVED"))
                .andExpect(jsonPath("$.result.targetFound").value(false))
                .andExpect(jsonPath("$.result.closedReportCount").value(1));
    }
}
