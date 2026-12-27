package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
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

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #182 내 지도 목록(GET /api/map)의 nickname·profileImage는 지도 소유자(OWNER 참여 행) 값이다.
 * 소유자 조회 JPQL을 실제 DB(H2)로 확인한다.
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
@DisplayName("내 지도 목록 API 소유자 정보 (GET /api/map, #182)")
class MapListOwnerApiTest {

    private static final String API = "/api/map";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);

    @Test
    @DisplayName("참여 지도는 소유자의 nickname·profileImage, 내가 만든 지도는 내 값이다")
    void joinedMapShowsOwnerAndOwnedMapShowsMe() throws Exception {
        User me = saveUser("me", ImageType.DUCK);
        User owner = saveUser("owner", ImageType.FOX);

        Map myMap = saveMap("내 지도", me);
        Map joinedMap = saveMap("참여 지도", owner);
        joinedMap.getParticipations().add(participation(joinedMap, me, MapRole.MEMBER, MapAuthority.READ));
        mapRepository.save(joinedMap);
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.maps", hasSize(2)))
                // 참여 지도: 소유자 값
                .andExpect(jsonPath(item(joinedMap) + ".host", contains(false)))
                .andExpect(jsonPath(item(joinedMap) + ".myAuthority", contains("READ")))
                .andExpect(jsonPath(item(joinedMap) + ".nickname", contains(owner.getNickname())))
                .andExpect(jsonPath(item(joinedMap) + ".profileImage.imageSource", contains("CUSTOM")))
                .andExpect(jsonPath(item(joinedMap) + ".profileImage.customImageType", contains("FOX")))
                .andExpect(jsonPath(item(joinedMap) + ".participantCount", contains(2)))
                // 내가 만든 지도: 내 값 (기존과 같음)
                .andExpect(jsonPath(item(myMap) + ".host", contains(true)))
                .andExpect(jsonPath(item(myMap) + ".nickname", contains(me.getNickname())))
                .andExpect(jsonPath(item(myMap) + ".profileImage.customImageType", contains("DUCK")));
    }

    @Test
    @DisplayName("소유자 참여 행이 없는 지도가 섞여도 목록은 성공하고, 그 지도는 탈퇴 회원 닉네임·profileImage null로 나온다")
    void mapWithoutOwnerDoesNotBreakList() throws Exception {
        User me = saveUser("me2", ImageType.DUCK);
        User owner = saveUser("owner2", ImageType.FOX);

        Map myMap = saveMap("내 지도", me);
        Map orphanMap = saveMap("주인 없는 지도", owner);
        orphanMap.getParticipations().add(participation(orphanMap, me, MapRole.MEMBER, MapAuthority.READ));
        mapRepository.save(orphanMap);
        entityManager.flush();
        // 소유자 탈퇴 등으로 OWNER 참여 행만 사라진 상태
        jdbcTemplate.update("DELETE FROM map_participation WHERE map_id = ? AND role = 'OWNER'", orphanMap.getId());
        entityManager.clear();

        mockMvc.perform(get(API).header("Authorization", bearer(me)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.maps", hasSize(2)))
                .andExpect(jsonPath(item(orphanMap) + ".host", contains(false)))
                .andExpect(jsonPath(item(orphanMap) + ".nickname", contains(UserConstant.WITHDRAWN_USER_NICKNAME)))
                .andExpect(jsonPath(item(orphanMap) + ".profileImage", contains((Object) null)))
                .andExpect(jsonPath(item(myMap) + ".nickname", contains(me.getNickname())));
    }

    private String item(Map map) {
        return "$.result.maps[?(@.mapId == " + map.getId() + ")]";
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private User saveUser(String name, ImageType imageType) {
        return userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(imageType)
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
}
