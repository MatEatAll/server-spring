package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #177 받은 초대 목록 API (GET /api/map/invitations/received)
 * 리포지토리 JPQL(PENDING만, 이미 참여 중인 지도 제외, 다른 사람 초대 제외, 최신순)을 실제 DB(H2)로 확인한다.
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
@DisplayName("받은 초대 목록 API (GET /api/map/invitations/received)")
class ReceivedInvitationsApiTest {

    private static final String API = "/api/map/invitations/received";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private MapInvitationRepository mapInvitationRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("토큰 없이 호출하면 401, 본문 code는 USER400-4 (기존 지도 API와 같음)")
    void noTokenIsUnauthorized() throws Exception {
        mockMvc.perform(get(API))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
    }

    @Test
    @DisplayName("PENDING 초대만, 이미 참여 중인 지도(소유자로서 받은 참여 요청 포함)와 다른 사람의 초대는 빼고 최신순으로 준다")
    void returnsOnlyMyPendingInvitations() throws Exception {
        User me = saveUser("me");
        User inviterA = saveUser("inviterA");
        User inviterB = saveUser("inviterB");
        User requester = saveUser("requester");
        User other = saveUser("other");

        Map mapA = saveMap("A 지도", inviterA);                 // 나를 초대(PENDING) → 포함
        Map mapB = saveMap("B 지도", inviterB);                 // 나를 초대(PENDING, 더 오래됨) → 포함
        Map mapAccepted = saveMap("수락한 지도", inviterA);      // ACCEPTED → 제외
        Map mapDeclined = saveMap("거절한 지도", inviterB);      // DECLINED → 제외
        Map myMap = saveMap("내 지도", me);                     // 내가 소유자, requester의 참여 요청(받는 사람 = 나) → 제외
        Map alreadyMember = saveMap("이미 멤버인 지도", inviterB); // 나를 초대(PENDING)했지만 이미 멤버 → 제외
        alreadyMember.getParticipations().add(participation(alreadyMember, me, MapRole.MEMBER, MapAuthority.READ));
        mapRepository.save(alreadyMember);

        MapInvitation invitationA = saveInvitation(mapA, inviterA, me, InvitationStatus.PENDING);
        MapInvitation invitationB = saveInvitation(mapB, inviterB, me, InvitationStatus.PENDING);
        saveInvitation(mapAccepted, inviterA, me, InvitationStatus.ACCEPTED);
        saveInvitation(mapDeclined, inviterB, me, InvitationStatus.DECLINED);
        saveInvitation(myMap, requester, me, InvitationStatus.PENDING);
        saveInvitation(alreadyMember, inviterB, me, InvitationStatus.PENDING);
        saveInvitation(mapA, inviterA, other, InvitationStatus.PENDING); // 다른 사람이 받은 초대 → 제외
        entityManager.flush();

        // 처음 만든 초대 행은 created_at = updated_at이다. 받은 시각은 updated_at 기준이라(#223) 두 칸을 함께 옮긴다
        jdbcTemplate.update("UPDATE map_invitation SET created_at = ?, updated_at = ? WHERE id = ?", "2026-12-26 17:56:03", "2026-12-26 17:56:03", invitationA.getId());
        jdbcTemplate.update("UPDATE map_invitation SET created_at = ?, updated_at = ? WHERE id = ?", "2026-12-25 09:00:00", "2026-12-25 09:00:00", invitationB.getId());
        entityManager.clear();

        // 리포지토리 쿼리 직접 확인
        List<Long> ids = mapInvitationRepository.findReceivedInvitations(me.getId(), InvitationStatus.PENDING).stream()
                .map(MapInvitation::getId)
                .toList();
        assertThat(ids).containsExactly(invitationA.getId(), invitationB.getId());
        entityManager.clear();

        String token = jwtTokenProvider.generateToken(me.getId(), List.of("ROLE_USER")).getAccessToken();
        mockMvc.perform(get(API).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.invitations", hasSize(2)))
                .andExpect(jsonPath("$.result.invitations[0].mapInvitationId").value(invitationA.getId()))
                .andExpect(jsonPath("$.result.invitations[0].mapId").value(mapA.getId()))
                .andExpect(jsonPath("$.result.invitations[0].title").value("A 지도"))
                .andExpect(jsonPath("$.result.invitations[0].description").value("설명"))
                .andExpect(jsonPath("$.result.invitations[0].markerCount").value(0))
                .andExpect(jsonPath("$.result.invitations[0].participantCount").value(1))
                .andExpect(jsonPath("$.result.invitations[0].inviterId").value(inviterA.getId()))
                .andExpect(jsonPath("$.result.invitations[0].inviterNickname").value(inviterA.getNickname()))
                .andExpect(jsonPath("$.result.invitations[0].inviterProfileImage.imageSource").value("CUSTOM"))
                .andExpect(jsonPath("$.result.invitations[0].inviterProfileImage.customImageType").value("CAT"))
                .andExpect(jsonPath("$.result.invitations[0].invitedAt").value("2026-12-26T17:56:03"))
                .andExpect(jsonPath("$.result.invitations[1].mapInvitationId").value(invitationB.getId()))
                .andExpect(jsonPath("$.result.invitations[1].title").value("B 지도"));
    }

    @Test
    @DisplayName("받은 PENDING 초대가 없으면 빈 목록")
    void emptyWhenNoInvitation() throws Exception {
        User me = saveUser("lonely");
        String token = jwtTokenProvider.generateToken(me.getId(), List.of("ROLE_USER")).getAccessToken();

        mockMvc.perform(get(API).header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.invitations", hasSize(0)));
    }

    private User saveUser(String name) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.CAT)
                .build());
    }

    private Map saveMap(String title, User owner) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .build();
        map.getParticipations().add(participation(map, owner, MapRole.OWNER, MapAuthority.ALL));
        return mapRepository.save(map);
    }

    private static MapParticipation participation(Map map, User user, MapRole role, MapAuthority authority) {
        return MapParticipation.builder().map(map).user(user).role(role).authority(authority).build();
    }

    private MapInvitation saveInvitation(Map map, User sender, User receiver, InvitationStatus status) {
        return mapInvitationRepository.save(MapInvitation.builder()
                .map(map)
                .sender(sender)
                .receiver(receiver)
                .status(status)
                .build());
    }
}
