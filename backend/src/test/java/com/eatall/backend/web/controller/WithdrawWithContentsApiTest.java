package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.entity.chat.ChatMessage;
import com.eatall.backend.domain.entity.chat.ChatMessageType;
import com.eatall.backend.domain.entity.chat.ChatReadStatus;
import com.eatall.backend.domain.entity.chat.ChatRoom;
import com.eatall.backend.domain.entity.chat.SenderType;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #212-1 리뷰·마커·문의 채팅이 있는 회원의 탈퇴(DELETE /api/user/withdraw, 파라미터 없음 = 예전 앱).
 * #204 약관 동의 기록(user_terms_agreement)이 있는 회원의 탈퇴도 함께 확인한다.
 * 탈퇴는 커밋 때 외래 키를 검사하므로 클래스에 @Transactional을 두지 않는다(붙이면 테스트 트랜잭션에 합쳐져
 * 커밋·flush가 일어나지 않아 거절이 재현되지 않는다). 데이터는 실제로 커밋하고 @AfterEach에서 지운다.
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
@DisplayName("리뷰·마커·문의 채팅이 있는 회원 탈퇴 (#212)")
class WithdrawWithContentsApiTest {

    private static final String WITHDRAW = "/api/user/withdraw";
    private static final String WITHDRAWN_NICKNAME = "존재하지 않는 회원입니다";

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

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final List<Long> userIds = new ArrayList<>();
    private final List<Long> mapIds = new ArrayList<>();
    private final List<Long> roomIds = new ArrayList<>();
    private final List<Long> reportIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (Long roomId : roomIds) {
            jdbcTemplate.update("DELETE FROM chat_read_statuses WHERE room_id = ?", roomId);
            jdbcTemplate.update("DELETE FROM chat_messages WHERE room_id = ?", roomId);
            jdbcTemplate.update("DELETE FROM chat_rooms WHERE id = ?", roomId);
        }
        for (Long mapId : mapIds) {
            jdbcTemplate.update("DELETE FROM review WHERE marker_id IN (SELECT id FROM marker WHERE map_id = ?)", mapId);
            jdbcTemplate.update("DELETE FROM marker WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map_participation WHERE map_id = ?", mapId);
            jdbcTemplate.update("DELETE FROM map WHERE id = ?", mapId);
        }
        for (Long reportId : reportIds) {
            jdbcTemplate.update("DELETE FROM report WHERE id = ?", reportId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM report WHERE reporter_id = ?", userId);
            jdbcTemplate.update("DELETE FROM user_block WHERE blocker_id = ? OR blocked_id = ?", userId, userId);
        }
        for (Long userId : userIds) {
            jdbcTemplate.update("DELETE FROM user_terms_agreement WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
        }
    }

    // ---- 완료 기준 1: 리뷰·마커·문의 채팅이 있어도 파라미터 없는 탈퇴가 성공한다 ----

    @Test
    @DisplayName("리뷰·마커·문의 채팅이 있는 회원이 파라미터 없이 탈퇴하면 성공하고, 리뷰·마커는 작성자 없이 남고 문의 채팅은 지워진다")
    void 리뷰_마커_문의채팅이_있는_회원_탈퇴_성공() throws Exception {
        Fixture f = fixture();
        Long roomId = f.roomId;

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(f.leaver, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        // 리뷰·마커는 남고 작성자만 비워진다(지운 마커 위 리뷰·지운 마커 포함)
        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?)", f.leaverReview, f.reviewOnDeletedMarker)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM review WHERE user_id = ?", f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id IN (?, ?) AND user_id IS NULL", f.leaverMarker, f.leaverDeletedMarker)).isEqualTo(2);
        // 다른 사람 리뷰는 그대로
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id = ?", f.otherReview, f.other)).isOne();
        // 탈퇴자의 문의 방·메시지·읽음 표시(관리자 것 포함)는 지워진다
        assertThat(count("SELECT COUNT(*) FROM chat_rooms WHERE id = ?", roomId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM chat_messages WHERE room_id = ?", roomId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM chat_read_statuses WHERE room_id = ?", roomId)).isZero();
        // 다른 회원의 문의 방은 그대로
        assertThat(count("SELECT COUNT(*) FROM chat_rooms WHERE id = ?", f.otherRoomId)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_messages WHERE room_id = ?", f.otherRoomId)).isOne();
    }

    @Test
    @DisplayName("문의 채팅 없이 리뷰·마커만 있는 회원도 탈퇴가 성공하고 리뷰·마커는 작성자 없이 남는다")
    void 리뷰_마커만_있는_회원_탈퇴_성공() throws Exception {
        Long[] ids = inTx(() -> {
            User writer = saveUser("writer", RoleType.ROLE_USER, null);
            Map map = saveMap("내 지도", writer);
            // 다른 멤버가 있어야 지도가 남는다(#227: 혼자 쓰던 지도는 KEEP이어도 지워짐 — WithdrawContentsChoiceApiTest)
            entityManager.persist(MapParticipation.builder()
                    .map(map).user(saveUser("mate", RoleType.ROLE_USER, null))
                    .role(MapRole.MEMBER).authority(MapAuthority.READ).build());
            Marker marker = saveMarker(map, writer, "내 마커", "서울 중구 을지로 5", false);
            Review review = saveReview(marker, writer);
            return new Long[]{writer.getId(), marker.getId(), review.getId()};
        });

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(ids[0], "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", ids[0])).isZero();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", ids[1])).isOne();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND user_id IS NULL", ids[2])).isOne();
    }

    @Test
    @DisplayName("관리자 계정이 탈퇴하면 남의 문의 방에 보낸 답장은 보낸 사람 없이 남고, 관리자의 읽음 표시만 지워진다")
    void 관리자_탈퇴_때_남의_방_답장은_보낸사람_없이_남는다() throws Exception {
        Long admin = inTx(() -> saveUser("admin", RoleType.ROLE_ADMIN, null).getId());
        Long customer = inTx(() -> saveUser("customer", RoleType.ROLE_USER, null).getId());
        Long[] ids = inTx(() -> {
            User adminUser = entityManager.find(User.class, admin);
            User customerUser = entityManager.find(User.class, customer);
            ChatRoom room = saveRoom(customerUser);
            saveMessage(room, customerUser, SenderType.USER, "문의합니다");
            ChatMessage reply = saveMessage(room, adminUser, SenderType.ADMIN, "답변입니다");
            saveReadStatus(room, adminUser);
            saveReadStatus(room, customerUser);
            return new Long[]{room.getId(), reply.getId()};
        });
        Long roomId = ids[0];
        Long replyId = ids[1];

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(admin, "ROLE_ADMIN")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", admin)).isZero();
        assertThat(count("SELECT COUNT(*) FROM chat_rooms WHERE id = ?", roomId)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_messages WHERE room_id = ?", roomId)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM chat_messages WHERE id = ? AND sender_id IS NULL", replyId)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_read_statuses WHERE room_id = ?", roomId)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_read_statuses WHERE room_id = ? AND user_id = ?", roomId, customer)).isOne();
    }

    @Test
    @DisplayName("리뷰·마커·채팅이 하나도 없는 회원의 탈퇴도 그대로 성공한다")
    void 아무것도_없는_회원_탈퇴_성공() throws Exception {
        Long lonely = inTx(() -> saveUser("lonely", RoleType.ROLE_USER, null).getId());

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(lonely, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", lonely)).isZero();
    }

    @Test
    @DisplayName("약관 동의 기록(#204)이 있는 회원도 리뷰·마커·문의 채팅과 함께 탈퇴가 성공하고 그 회원의 동의 행만 지워진다")
    void 약관_동의_기록이_있는_회원_탈퇴_성공() throws Exception {
        Fixture f = fixture();
        agree(f.leaver, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"},"
                + "{\"type\":\"PRIVACY_POLICY\",\"version\":\"1\"}]");
        agree(f.leaver, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"2\"}]");
        agree(f.other, "[{\"type\":\"TERMS_OF_SERVICE\",\"version\":\"1\"}]");
        assertThat(count("SELECT COUNT(*) FROM user_terms_agreement WHERE user_id = ?", f.leaver)).isEqualTo(3);

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(f.leaver, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM user_terms_agreement WHERE user_id = ?", f.leaver)).isZero();
        // 다른 회원의 동의 기록과 #212 정리 결과는 그대로
        assertThat(count("SELECT COUNT(*) FROM user_terms_agreement WHERE user_id = ?", f.other)).isOne();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.leaverMarker)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_rooms WHERE id = ?", f.roomId)).isZero();
    }

    @Test
    @DisplayName("#201 초대 링크를 만든 소유자와 강퇴 기록이 있는 회원도 탈퇴가 성공하고, 그 링크·강퇴 기록만 지워진다")
    void 초대_링크와_강퇴_기록이_있는_회원_탈퇴_성공() throws Exception {
        Long[] ids = inTx(() -> {
            User owner = saveUser("linkowner", RoleType.ROLE_USER, null);
            User kicked = saveUser("kicked", RoleType.ROLE_USER, null);
            Map map = saveMap("링크 지도", owner);
            entityManager.persist(MapParticipation.builder()
                    .map(map).user(kicked).role(MapRole.MEMBER).authority(MapAuthority.READ).build());
            // 강퇴 뒤에도 남는 멤버. 소유자 혼자 남으면 #227에서 소유자 탈퇴 때 지도가 지워지므로(혼자 쓰던 지도) '지도는 남는다'를 보려고 둔다
            entityManager.persist(MapParticipation.builder()
                    .map(map).user(saveUser("stayer", RoleType.ROLE_USER, null))
                    .role(MapRole.MEMBER).authority(MapAuthority.READ).build());
            return new Long[]{owner.getId(), kicked.getId(), map.getId()};
        });
        Long owner = ids[0];
        Long kicked = ids[1];
        Long mapId = ids[2];

        mockMvc.perform(post("/api/map/" + mapId + "/invite-link").header("Authorization", bearer(owner, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.active").value(true));
        mockMvc.perform(delete("/api/map/" + mapId + "/members")
                        .header("Authorization", bearer(owner, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userIds\":[" + kicked + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
        assertThat(count("SELECT COUNT(*) FROM map_invite_link WHERE created_by_id = ?", owner)).isOne();
        assertThat(count("SELECT COUNT(*) FROM map_member_ban WHERE user_id = ?", kicked)).isOne();

        // 강퇴된 회원 탈퇴 → 그 사람의 강퇴 기록만 지워진다
        withdraw(kicked);
        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", kicked)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_member_ban WHERE user_id = ?", kicked)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_invite_link WHERE created_by_id = ?", owner)).isOne();

        // 링크를 만든 소유자 탈퇴 → 그 링크가 지워지고 지도는 남는다(#212와 같음)
        withdraw(owner);
        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", owner)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map_invite_link WHERE map_id = ?", mapId)).isZero();
        assertThat(count("SELECT COUNT(*) FROM map WHERE id = ?", mapId)).isOne();
    }

    @Test
    @DisplayName("#204 차단한 기록·차단당한 기록이 모두 있는 회원도 리뷰·마커·문의 채팅과 함께 탈퇴가 성공하고, 그 회원이 낀 차단 행만 지워진다")
    void 차단_기록이_있는_회원_탈퇴_성공() throws Exception {
        Fixture f = fixture();
        Long third = inTx(() -> saveUser("third", RoleType.ROLE_USER, null).getId());
        blockByApi(f.leaver, f.other);   // 탈퇴자가 차단한 행
        blockByApi(f.other, f.leaver);   // 탈퇴자가 차단당한 행
        blockByApi(f.other, third);      // 탈퇴자와 관계없는 행
        assertThat(count("SELECT COUNT(*) FROM user_block WHERE blocker_id = ? OR blocked_id = ?", f.leaver, f.leaver)).isEqualTo(2);

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(f.leaver, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM user_block WHERE blocker_id = ? OR blocked_id = ?", f.leaver, f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ?", f.other, third)).isOne();
        // #212 정리 결과는 그대로
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.leaverMarker)).isOne();
        assertThat(count("SELECT COUNT(*) FROM chat_rooms WHERE id = ?", f.roomId)).isZero();
    }

    @Test
    @DisplayName("신고 기록(#204)이 있는 회원 탈퇴: 탈퇴자가 한 신고는 신고자만 비워 남기고, 탈퇴자가 신고당한 기록도 남는다")
    void 신고_기록이_있는_회원_탈퇴_성공() throws Exception {
        Fixture f = fixture();
        Long third = inTx(() -> saveUser("third", RoleType.ROLE_USER, null).getId());
        Long byLeaver = reportByApi(f.leaver, "USER", f.other);          // 탈퇴자가 한 신고
        Long againstLeaver = reportByApi(f.other, "USER", f.leaver);     // 탈퇴자가 신고당한 기록
        Long unrelated = reportByApi(f.other, "USER", third);            // 관계없는 신고
        Long reviewReport = reportByApi(f.leaver, "REVIEW", f.otherReview); // 탈퇴자가 한 리뷰 신고

        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(f.leaver, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        assertThat(count("SELECT COUNT(*) FROM report WHERE id IN (?, ?) AND reporter_id IS NULL", byLeaver, reviewReport)).isEqualTo(2);
        assertThat(count("SELECT COUNT(*) FROM report WHERE id = ? AND reporter_id = ? AND target_user_id = ?",
                againstLeaver, f.other, f.leaver)).isOne();
        assertThat(count("SELECT COUNT(*) FROM report WHERE id = ? AND reporter_id = ?", unrelated, f.other)).isOne();
        // #212 정리 결과는 그대로
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.leaverMarker)).isOne();
    }

    @Test
    @DisplayName("신고 기록(#204)이 있는 회원이 contents=DELETE(#227)로 탈퇴: 성공하고, 탈퇴자가 한 신고는 신고자만 비고, 지워진 리뷰를 가리키던 신고도 남는다")
    void 신고_기록이_있는_회원_DELETE_탈퇴_성공() throws Exception {
        Fixture f = fixture();
        Long byLeaver = reportByApi(f.leaver, "REVIEW", f.otherReview);          // 탈퇴자가 한 리뷰 신고
        Long onLeaverReview = reportByApi(f.other, "REVIEW", f.leaverReview);    // 탈퇴자 리뷰(DELETE로 지워짐)에 대한 신고
        Long againstLeaver = reportByApi(f.other, "USER", f.leaver);             // 탈퇴자가 신고당한 기록

        mockMvc.perform(delete(WITHDRAW).param("contents", "DELETE")
                        .header("Authorization", bearer(f.leaver, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.code").value("OK200"));

        assertThat(count("SELECT COUNT(*) FROM users WHERE id = ?", f.leaver)).isZero();
        // #227 DELETE 결과: 탈퇴자 리뷰는 지워지고, 남의 리뷰가 있는 마커는 작성자 없이 남는다
        assertThat(count("SELECT COUNT(*) FROM review WHERE id IN (?, ?)", f.leaverReview, f.reviewOnDeletedMarker)).isZero();
        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ?", f.otherReview)).isOne();
        assertThat(count("SELECT COUNT(*) FROM marker WHERE id = ? AND user_id IS NULL", f.leaverMarker)).isOne();
        // #204 신고 정리: 탈퇴자가 한 신고는 신고자만 비고, 지워진 대상을 가리키는 신고·탈퇴자가 신고당한 기록은 그대로
        assertThat(count("SELECT COUNT(*) FROM report WHERE id = ? AND reporter_id IS NULL", byLeaver)).isOne();
        assertThat(count("SELECT COUNT(*) FROM report WHERE id = ? AND reporter_id = ? AND target_id = ? AND status = 'PENDING'",
                onLeaverReview, f.other, f.leaverReview)).isOne();
        assertThat(count("SELECT COUNT(*) FROM report WHERE id = ? AND reporter_id = ? AND target_user_id = ?",
                againstLeaver, f.other, f.leaver)).isOne();
    }

    // ---- 완료 기준 2: 탈퇴 뒤 조회 API가 500 없이 작성자 없는 값으로 응답한다 ----

    @Test
    @DisplayName("탈퇴 뒤 지도 마커 목록에 그 마커가 남아 있고 createUserId는 null, createUserName은 '존재하지 않는 회원입니다'다")
    void 탈퇴_뒤_지도_마커_목록에_작성자_없는_마커가_나온다() throws Exception {
        Fixture f = fixture();
        withdraw(f.leaver);

        String item = "$.result[?(@.markerId == " + f.leaverMarker + ")]";
        mockMvc.perform(get("/api/markers/map/" + f.mapId).header("Authorization", bearer(f.other, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath(item, hasSize(1)))
                .andExpect(jsonPath(item + ".createUserId", contains(nullValue())))
                .andExpect(jsonPath(item + ".createUserName", contains(WITHDRAWN_NICKNAME)))
                .andExpect(jsonPath(item + ".reviewCount", contains(2)));

        mockMvc.perform(get("/api/markers/" + f.leaverMarker).header("Authorization", bearer(f.other, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.createUserId").value(nullValue()))
                .andExpect(jsonPath("$.result.createUserName").value(WITHDRAWN_NICKNAME));
    }

    @Test
    @DisplayName("탈퇴 뒤 마커별 리뷰 목록·리뷰 상세는 userId null, userNickname '존재하지 않는 회원입니다', profileImage null로 응답한다")
    void 탈퇴_뒤_리뷰_조회는_작성자_없는_값으로_응답한다() throws Exception {
        Fixture f = fixture();
        withdraw(f.leaver);

        String item = "$.result.reviews[?(@.reviewId == " + f.leaverReview + ")]";
        mockMvc.perform(get("/api/reviews/marker/" + f.leaverMarker).header("Authorization", bearer(f.other, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.reviews", hasSize(2)))
                .andExpect(jsonPath(item + ".userId", contains(nullValue())))
                .andExpect(jsonPath(item + ".userNickname", contains(WITHDRAWN_NICKNAME)))
                .andExpect(jsonPath(item + ".profileImage", contains(nullValue())));

        mockMvc.perform(get("/api/reviews/" + f.leaverReview).header("Authorization", bearer(f.other, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.userId").value(nullValue()))
                .andExpect(jsonPath("$.result.userNickname").value(WITHDRAWN_NICKNAME))
                .andExpect(jsonPath("$.result.profileImage").value(nullValue()));
    }

    @Test
    @DisplayName("작성자 없는 리뷰를 다른 멤버가 수정(JSON)·삭제하면 500이 아니라 REVIEW400-1이고 리뷰는 그대로다")
    void 작성자_없는_리뷰_수정_삭제는_REVIEW400_1() throws Exception {
        Fixture f = fixture();
        withdraw(f.leaver);

        mockMvc.perform(put("/api/reviews/" + f.leaverReview)
                        .header("Authorization", bearer(f.other, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"남의 리뷰 수정\",\"liked\":true,\"disliked\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REVIEW400-1"));

        mockMvc.perform(delete("/api/reviews/" + f.leaverReview).header("Authorization", bearer(f.other, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("REVIEW400-1"));

        assertThat(count("SELECT COUNT(*) FROM review WHERE id = ? AND content = '맛있어요'", f.leaverReview)).isOne();
    }

    // ---- 준비 ----

    private record Fixture(Long leaver, Long other, Long mapId, Long leaverMarker, Long leaverDeletedMarker,
                           Long leaverReview, Long reviewOnDeletedMarker, Long otherReview,
                           Long roomId, Long otherRoomId) {
    }

    /**
     * 탈퇴자(leaver)와 다른 멤버(other)가 같은 지도에 참여하고,
     * 탈퇴자 마커(활성·지운 것)·리뷰, 다른 멤버의 리뷰, 탈퇴자 문의 방(메시지·읽음 표시, 관리자 답장·읽음 포함),
     * 다른 회원의 문의 방을 만든다.
     */
    private Fixture fixture() {
        return inTx(() -> {
            User leaver = saveUser("leaver", RoleType.ROLE_USER, null);
            User other = saveUser("other", RoleType.ROLE_USER, null);
            User admin = saveUser("admin", RoleType.ROLE_ADMIN, null);
            Map map = saveMap("함께 쓰는 지도", other);
            entityManager.persist(MapParticipation.builder()
                    .map(map).user(leaver).role(MapRole.MEMBER).authority(MapAuthority.EDIT).build());

            Marker marker = saveMarker(map, leaver, "탈퇴자 마커", "서울 중구 을지로 1", false);
            Marker deletedMarker = saveMarker(map, leaver, "탈퇴자 지운 마커", "서울 중구 을지로 2", true);
            Review leaverReview = saveReview(marker, leaver);
            Review otherReview = saveReview(marker, other);
            Review onDeleted = saveReview(deletedMarker, leaver);

            ChatRoom room = saveRoom(leaver);
            saveMessage(room, leaver, SenderType.USER, "문의합니다");
            saveMessage(room, admin, SenderType.ADMIN, "답변입니다");
            saveReadStatus(room, leaver);
            saveReadStatus(room, admin);

            ChatRoom otherRoom = saveRoom(other);
            saveMessage(otherRoom, other, SenderType.USER, "다른 회원 문의");

            return new Fixture(leaver.getId(), other.getId(), map.getId(), marker.getId(), deletedMarker.getId(),
                    leaverReview.getId(), onDeleted.getId(), otherReview.getId(), room.getId(), otherRoom.getId());
        });
    }

    private void withdraw(Long userId) throws Exception {
        mockMvc.perform(delete(WITHDRAW).header("Authorization", bearer(userId, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private void agree(Long userId, String agreementsJson) throws Exception {
        mockMvc.perform(post("/api/user/terms-agreements")
                        .header("Authorization", bearer(userId, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agreements\":" + agreementsJson + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private void blockByApi(Long blockerId, Long targetId) throws Exception {
        mockMvc.perform(post("/api/user/blocks/" + targetId)
                        .header("Authorization", bearer(blockerId, "ROLE_USER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
    }

    private Long reportByApi(Long reporterId, String targetType, Long targetId) throws Exception {
        String body = mockMvc.perform(post("/api/reports")
                        .header("Authorization", bearer(reporterId, "ROLE_USER"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetType\":\"" + targetType + "\",\"targetId\":" + targetId + ",\"reason\":\"SPAM\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andReturn().getResponse().getContentAsString();
        Long reportId = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body).at("/result/reportId").asLong();
        reportIds.add(reportId);
        return reportId;
    }

    private <T> T inTx(Supplier<T> work) {
        return transactionTemplate.execute(status -> work.get());
    }

    private long count(String sql, Object... args) {
        Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
        return value == null ? 0 : value;
    }

    private String bearer(Long userId, String role) {
        return "Bearer " + jwtTokenProvider.generateToken(userId, List.of(role)).getAccessToken();
    }

    private User saveUser(String name, RoleType role, String profileImage) {
        User user = User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(role)
                .customImageType(profileImage == null ? ImageType.CAT : null)
                .profileImage(profileImage)
                .build();
        entityManager.persist(user);
        userIds.add(user.getId());
        return user;
    }

    private Map saveMap(String title, User owner) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        entityManager.persist(map);
        entityManager.persist(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        mapIds.add(map.getId());
        return map;
    }

    private Marker saveMarker(Map map, User owner, String name, String roadAddress, boolean deleted) {
        Marker marker = Marker.builder()
                .map(map)
                .user(owner)
                .name(name)
                .foodCategory(FoodType.KOREAN)
                .roadAddress(roadAddress)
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

    private Review saveReview(Marker marker, User writer) {
        Review review = Review.builder()
                .marker(marker)
                .user(writer)
                .content("맛있어요")
                .liked(true)
                .disliked(false)
                .build();
        entityManager.persist(review);
        return review;
    }

    private ChatRoom saveRoom(User customer) {
        ChatRoom room = ChatRoom.builder()
                .customer(customer)
                .title(customer.getNickname() + "님의 1:1 문의")
                .build();
        entityManager.persist(room);
        roomIds.add(room.getId());
        return room;
    }

    private ChatMessage saveMessage(ChatRoom room, User sender, SenderType senderType, String content) {
        ChatMessage message = ChatMessage.builder()
                .room(room)
                .type(ChatMessageType.MESSAGE)
                .senderType(senderType)
                .sender(sender)
                .content(content)
                .build();
        entityManager.persist(message);
        return message;
    }

    private void saveReadStatus(ChatRoom room, User user) {
        entityManager.persist(ChatReadStatus.builder()
                .room(room)
                .user(user)
                .lastReadMessageId(null)
                .build());
    }
}
