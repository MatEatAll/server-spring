package com.eatall.backend.web.controller;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ReportReason;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #204 신고 (세 번째 PR) — 앱이 부르는 신고하기 POST /api/reports.
 * 대상 4종(리뷰·마커·지도·사용자)·이유·덧붙임 저장과 스냅숏, 검사 순서(종류·이유 → 대상 → 내 것),
 * 중복 신고 D1(성공 + alreadyReported, 같은 reportId), 처리된 신고 재신고 되살리기를 실제 DB(H2)로 확인한다.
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
@DisplayName("신고하기 API (#204)")
class ReportApiTest extends ReportApiTestSupport {

    // ===== 인증·요청 형식 =====

    @Test
    @DisplayName("토큰 없이 신고하면 401 COMMON401")
    void 토큰없이_401() throws Exception {
        mockMvc.perform(post(REPORTS).contentType("application/json")
                        .content("{\"targetType\":\"USER\",\"targetId\":1,\"reason\":\"SPAM\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("COMMON401"));
    }

    @Test
    @DisplayName("targetType·targetId·reason 중 하나라도 빠지면 VALIDATION400-1, 저장 안 함")
    void 필수값_누락_VALIDATION400_1() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        json(post(REPORTS), me, "{\"targetId\":" + target.getId() + ",\"reason\":\"SPAM\"}")
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-1"));
        json(post(REPORTS), me, "{\"targetType\":\"USER\",\"reason\":\"SPAM\"}")
                .andExpect(jsonPath("$.code").value("VALIDATION400-1"));
        json(post(REPORTS), me, "{\"targetType\":\"USER\",\"targetId\":" + target.getId() + "}")
                .andExpect(jsonPath("$.code").value("VALIDATION400-1"));
        assertThat(reportRepository.count()).isZero();
    }

    @Test
    @DisplayName("덧붙임 글이 500자를 넘으면 VALIDATION400-4, 500자는 저장된다")
    void detail_500자_초과_VALIDATION400_4() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        report(me, "USER", target.getId(), "OTHER", "가".repeat(501))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("VALIDATION400-4"));
        assertThat(reportRepository.count()).isZero();

        report(me, "USER", target.getId(), "OTHER", "가".repeat(500))
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    @Test
    @DisplayName("없는 종류나 이유는 REPORT400-1, 저장 안 함")
    void 없는_종류_이유는_REPORT400_1() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        report(me, "COMMENT", target.getId(), "SPAM", null)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT400-1"))
                .andExpect(jsonPath("$.message").value("신고 종류나 이유가 올바르지 않습니다."));
        report(me, "USER", target.getId(), "HATE", null)
                .andExpect(jsonPath("$.code").value("REPORT400-1"));
        report(me, "", target.getId(), "SPAM", null)
                .andExpect(jsonPath("$.code").value("REPORT400-1"));
        assertThat(reportRepository.count()).isZero();
    }

    // ===== 대상 4종 저장 =====

    @Test
    @DisplayName("리뷰 신고: 이유·덧붙임(앞뒤 공백 제거)·작성자·스냅숏(본문·사진·마커·지도·작성자)을 저장하고 alreadyReported false")
    void 리뷰_신고_저장_스냅숏() throws Exception {
        User owner = saveUser("owner");
        User writer = saveUser("writer");
        User me = saveUser("me");
        Map map = saveMap("함께 지도", owner);
        join(map, writer);
        join(map, me);
        Marker marker = saveMarker(map, owner, "국밥집");
        Review review = saveReview(marker, writer, "욕설이 들어간 리뷰", "/api/reviews/images/a.jpg", "/api/reviews/images/b.jpg");
        sync();

        String body = report(me, "REVIEW", review.getId(), "ABUSE", "  욕설이 있어요  ")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.reportId").isNumber())
                .andExpect(jsonPath("$.result.alreadyReported").value(false))
                .andExpect(jsonPath("$.result.reportedAt").isNotEmpty())
                .andReturn().getResponse().getContentAsString();

        Report saved = reportRow(objectMapper.readTree(body).at("/result/reportId").asLong());
        assertThat(saved.getReporter().getId()).isEqualTo(me.getId());
        assertThat(saved.getTargetType()).isEqualTo(ReportTargetType.REVIEW);
        assertThat(saved.getTargetId()).isEqualTo(review.getId());
        assertThat(saved.getTargetUserId()).isEqualTo(writer.getId());
        assertThat(saved.getReason()).isEqualTo(ReportReason.ABUSE);
        assertThat(saved.getDetail()).isEqualTo("욕설이 있어요");
        assertThat(saved.getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(saved.getAction()).isNull();
        assertThat(saved.getReportedAt()).isNotNull();

        JsonNode snapshot = objectMapper.readTree(saved.getTargetSnapshot());
        assertThat(snapshot.path("content").asText()).isEqualTo("욕설이 들어간 리뷰");
        assertThat(snapshot.path("imageUrls")).hasSize(2);
        assertThat(snapshot.path("imageUrls").get(0).asText()).isEqualTo("/api/reviews/images/a.jpg");
        assertThat(snapshot.path("markerId").asLong()).isEqualTo(marker.getId());
        assertThat(snapshot.path("mapId").asLong()).isEqualTo(map.getId());
        assertThat(snapshot.path("authorId").asLong()).isEqualTo(writer.getId());
        assertThat(snapshot.path("authorNickname").asText()).isEqualTo(writer.getNickname());
    }

    @Test
    @DisplayName("마커·지도·사용자 신고도 저장하고, 각 대상의 작성자·소유자·본인을 targetUserId로, 스냅숏을 남긴다. 종류·이유는 대소문자 무관")
    void 마커_지도_사용자_신고_저장_스냅숏() throws Exception {
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("나쁜 지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "광고가게");
        sync();

        Long markerReport = reportOk(me, "marker", marker.getId(), "spam");
        Long mapReport = reportOk(me, "Map", map.getId(), "Sexual");
        Long userReport = reportOk(me, "USER", owner.getId(), "FALSE_INFO");

        Report m = reportRow(markerReport);
        assertThat(m.getTargetType()).isEqualTo(ReportTargetType.MARKER);
        assertThat(m.getReason()).isEqualTo(ReportReason.SPAM);
        assertThat(m.getTargetUserId()).isEqualTo(owner.getId());
        JsonNode ms = objectMapper.readTree(m.getTargetSnapshot());
        assertThat(ms.path("name").asText()).isEqualTo("광고가게");
        assertThat(ms.path("mapId").asLong()).isEqualTo(map.getId());
        assertThat(ms.path("creatorId").asLong()).isEqualTo(owner.getId());

        Report p = reportRow(mapReport);
        assertThat(p.getTargetType()).isEqualTo(ReportTargetType.MAP);
        assertThat(p.getReason()).isEqualTo(ReportReason.SEXUAL);
        assertThat(p.getTargetUserId()).isEqualTo(owner.getId());
        JsonNode ps = objectMapper.readTree(p.getTargetSnapshot());
        assertThat(ps.path("title").asText()).isEqualTo("나쁜 지도");
        assertThat(ps.path("description").asText()).isEqualTo("나쁜 지도 설명");
        assertThat(ps.path("ownerId").asLong()).isEqualTo(owner.getId());

        Report u = reportRow(userReport);
        assertThat(u.getTargetType()).isEqualTo(ReportTargetType.USER);
        assertThat(u.getTargetUserId()).isEqualTo(owner.getId());
        assertThat(u.getDetail()).isNull();
        JsonNode us = objectMapper.readTree(u.getTargetSnapshot());
        assertThat(us.path("nickname").asText()).isEqualTo(owner.getNickname());
        assertThat(us.path("customImageType").asText()).isEqualTo("CAT");
    }

    @Test
    @DisplayName("공백뿐인 덧붙임 글은 null로 저장한다")
    void 공백_덧붙임은_null() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        String body = report(me, "USER", target.getId(), "OTHER", "   ")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();

        assertThat(reportRow(objectMapper.readTree(body).at("/result/reportId").asLong()).getDetail()).isNull();
    }

    @Test
    @DisplayName("지도 멤버(OWNER 아님)는 자기가 속한 지도도 신고할 수 있고, 참여하지 않은 지도도 신고할 수 있다")
    void 멤버와_비참여자_모두_지도_신고_가능() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        User stranger = saveUser("stranger");
        Map map = saveMap("지도", owner);
        join(map, member);
        sync();

        report(member, "MAP", map.getId(), "SPAM", null).andExpect(jsonPath("$.isSuccess").value(true));
        report(stranger, "MAP", map.getId(), "SPAM", null).andExpect(jsonPath("$.isSuccess").value(true));
    }

    // ===== 대상 없음·볼 수 없음 =====

    @Test
    @DisplayName("참여하지 않은 지도의 리뷰·마커, 지운 마커, 없는 리뷰·마커·지도·사용자는 REPORT404-1, 저장 안 함")
    void 볼수없는_대상은_REPORT404_1() throws Exception {
        User owner = saveUser("owner");
        User stranger = saveUser("stranger");
        Map map = saveMap("남의 지도", owner);
        Marker marker = saveMarker(map, owner, "가게");
        Marker deleted = saveMarker(map, owner, "지운가게");
        deleted.softDelete();
        Review review = saveReview(marker, owner, "리뷰");
        join(map, saveUser("member"));
        sync();

        report(stranger, "REVIEW", review.getId(), "SPAM", null)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT404-1"))
                .andExpect(jsonPath("$.message").value("신고할 대상을 찾을 수 없습니다."));
        report(stranger, "MARKER", marker.getId(), "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        report(owner, "MARKER", deleted.getId(), "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        report(stranger, "REVIEW", 999_999_999L, "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        report(stranger, "MARKER", 999_999_999L, "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        report(stranger, "MAP", 999_999_999L, "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        report(stranger, "USER", 999_999_999L, "SPAM", null).andExpect(jsonPath("$.code").value("REPORT404-1"));
        assertThat(reportRepository.count()).isZero();
    }

    @Test
    @DisplayName("없는 종류·이유 검사가 대상 검사보다 먼저다(없는 대상 + 없는 이유 = REPORT400-1)")
    void 종류_이유_검사가_대상보다_먼저() throws Exception {
        User me = saveUser("me");

        report(me, "REVIEW", 999_999_999L, "NOPE", null).andExpect(jsonPath("$.code").value("REPORT400-1"));
    }

    // ===== 내 것 =====

    @Test
    @DisplayName("내 리뷰·내가 만든 마커·내가 OWNER인 지도·나 자신은 REPORT400-2, 저장 안 함")
    void 내_글_나_자신은_REPORT400_2() throws Exception {
        User me = saveUser("me");
        Map myMap = saveMap("내 지도", me);
        Marker myMarker = saveMarker(myMap, me, "내 가게");
        Review myReview = saveReview(myMarker, me, "내 리뷰");
        sync();

        report(me, "REVIEW", myReview.getId(), "SPAM", null)
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REPORT400-2"))
                .andExpect(jsonPath("$.message").value("자신의 글이나 계정은 신고할 수 없습니다."));
        report(me, "MARKER", myMarker.getId(), "SPAM", null).andExpect(jsonPath("$.code").value("REPORT400-2"));
        report(me, "MAP", myMap.getId(), "SPAM", null).andExpect(jsonPath("$.code").value("REPORT400-2"));
        report(me, "USER", me.getId(), "SPAM", null).andExpect(jsonPath("$.code").value("REPORT400-2"));
        assertThat(reportRepository.count()).isZero();
    }

    @Test
    @DisplayName("작성자가 탈퇴한 리뷰(작성자 없음)는 내 것이 아니므로 신고할 수 있고 targetUserId는 null")
    void 작성자_없는_리뷰_신고_가능() throws Exception {
        User owner = saveUser("owner");
        User me = saveUser("me");
        Map map = saveMap("지도", owner);
        join(map, me);
        Marker marker = saveMarker(map, owner, "가게");
        Review orphan = saveReview(marker, null, "작성자 없는 리뷰");
        sync();

        Long reportId = reportOk(me, "REVIEW", orphan.getId(), "ABUSE");

        Report saved = reportRow(reportId);
        assertThat(saved.getTargetUserId()).isNull();
        assertThat(objectMapper.readTree(saved.getTargetSnapshot()).path("authorId").isNull()).isTrue();
    }

    // ===== 중복 신고 (PL 결정 D1) =====

    @Test
    @DisplayName("같은 대상을 다시 신고하면 성공·같은 reportId·alreadyReported true, 처음 이유·덧붙임과 신고 시각 유지, 행은 1개")
    void 같은_대상_재신고는_같은_reportId_alreadyReported_true() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");

        String first = report(me, "USER", target.getId(), "SPAM", "처음")
                .andReturn().getResponse().getContentAsString();
        sync();
        String second = report(me, "user", target.getId(), "ABUSE", "두번째")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"))
                .andExpect(jsonPath("$.result.alreadyReported").value(true))
                .andReturn().getResponse().getContentAsString();

        long firstId = objectMapper.readTree(first).at("/result/reportId").asLong();
        assertThat(objectMapper.readTree(second).at("/result/reportId").asLong()).isEqualTo(firstId);
        assertThat(objectMapper.readTree(second).at("/result/reportedAt").asText().substring(0, 19))
                .isEqualTo(objectMapper.readTree(first).at("/result/reportedAt").asText().substring(0, 19));
        assertThat(reportRepository.count()).isEqualTo(1);
        Report saved = reportRow(firstId);
        assertThat(saved.getReason()).isEqualTo(ReportReason.SPAM);
        assertThat(saved.getDetail()).isEqualTo("처음");
    }

    @Test
    @DisplayName("같은 대상을 다른 사람들이 신고하면 각자 한 행씩 쌓인다")
    void 다른_사람의_같은_대상_신고는_각자_저장() throws Exception {
        User a = saveUser("a");
        User b = saveUser("b");
        User target = saveUser("target");

        Long first = reportOk(a, "USER", target.getId(), "SPAM");
        Long second = reportOk(b, "USER", target.getId(), "SPAM");

        assertThat(first).isNotEqualTo(second);
        assertThat(reportRepository.count()).isEqualTo(2);
    }

    @Test
    @DisplayName("기각(DISMISSED)된 신고를 다시 하면 같은 행을 PENDING으로 되살리고 이유·덧붙임·시각을 새로 쓰며 처리 기록은 지운다")
    void 기각된_신고_재신고는_PENDING으로_되살림() throws Exception {
        User me = saveUser("me");
        User target = saveUser("target");
        User admin = saveUser("admin", com.eatall.backend.domain.enums.RoleType.ROLE_ADMIN);
        Long reportId = reportOk(me, "USER", target.getId(), "SPAM");
        resolve(admin, reportId, "{\"action\":\"DISMISS\",\"memo\":\"문제 없음\"}")
                .andExpect(jsonPath("$.isSuccess").value(true));
        sync();
        setReportedAt(reportId, LocalDateTime.of(2026, 12, 1, 9, 0, 0));

        String body = report(me, "USER", target.getId(), "ABUSE", "다시 신고")
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.reportId").value(reportId))
                .andExpect(jsonPath("$.result.alreadyReported").value(false))
                .andReturn().getResponse().getContentAsString();

        assertThat(objectMapper.readTree(body).at("/result/reportedAt").asText()).doesNotStartWith("2026-12-01T09:00");
        Report revived = reportRow(reportId);
        assertThat(revived.getStatus()).isEqualTo(ReportStatus.PENDING);
        assertThat(revived.getReason()).isEqualTo(ReportReason.ABUSE);
        assertThat(revived.getDetail()).isEqualTo("다시 신고");
        assertThat(revived.getAction()).isNull();
        assertThat(revived.getAdminMemo()).isNull();
        assertThat(revived.getProcessedAt()).isNull();
        assertThat(revived.getProcessedBy()).isNull();
        assertThat(revived.getReportedAt()).isAfter(LocalDateTime.of(2026, 12, 1, 9, 0, 0));
        assertThat(reportRepository.count()).isEqualTo(1);
    }
}
