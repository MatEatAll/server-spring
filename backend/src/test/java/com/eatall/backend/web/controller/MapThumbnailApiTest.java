package com.eatall.backend.web.controller;

import com.eatall.backend.config.jwt.JwtTokenProvider;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * #197 지도 대표 사진 API(PUT/DELETE /api/map/{mapId}/thumbnail)와 지도 목록 두 곳의 thumbnailUrl.
 * 실제 DB(H2)·실제 파일(임시 폴더)로 확인한다. 옛 파일은 커밋 뒤에 지우므로 클래스에 @Transactional을 두지 않고
 * 만든 데이터는 @AfterEach에서 지운다. 사진 파일은 리뷰 사진 폴더에 저장되고 리뷰 사진 주소로 열린다(설계 S1).
 */
@SpringBootTest(properties = {
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760",
        "spring.jpa.properties.hibernate.generate_statistics=true"
})
@AutoConfigureMockMvc
@DisplayName("지도 대표 사진 API (#197)")
class MapThumbnailApiTest {

    private static final Path UPLOAD_DIR = createTempDir();
    private static final String MAP_API = "/api/map";
    private static final String BASE_URL = "/api/reviews/images";

    @DynamicPropertySource
    static void 업로드_폴더(DynamicPropertyRegistry registry) {
        registry.add("file.review-upload.path", UPLOAD_DIR::toString);
    }

    private static Path createTempDir() {
        try {
            return Files.createTempDirectory("map-thumbnail-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JwtTokenProvider jwtTokenProvider;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private MapRepository mapRepository;
    @Autowired
    private MapParticipationRepository mapParticipationRepository;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private ObjectMapper objectMapper;

    private final String suffix = UUID.randomUUID().toString().substring(0, 8);
    private final List<Long> mapIds = new ArrayList<>();
    private final List<Long> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        mapIds.forEach(id -> mapRepository.findById(id).ifPresent(mapRepository::delete));
        userIds.forEach(id -> userRepository.findById(id).ifPresent(userRepository::delete));
    }

    // ---- 완료 기준 1: 올리면 내 지도 목록 thumbnailUrl로 열린다 ----

    @Test
    @DisplayName("소유자가 사진을 올리면 내 지도 목록 thumbnailUrl이 오고, 그 주소로 같은 사진이 열린다")
    void 소유자가_사진을_올리면_내_지도_목록_thumbnailUrl로_사진이_열린다() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner);
        byte[] bytes = {(byte) 0xFF, (byte) 0xD8, 1, 2, 3, 4};

        String url = upload(owner, map, image("photo.jpg", bytes));

        assertThat(url).startsWith(BASE_URL + "/map_").endsWith(".jpg");
        mockMvc.perform(get(MAP_API).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath(item(map) + ".thumbnailUrl", contains(url)));

        mockMvc.perform(get(url).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.IMAGE_JPEG))
                .andExpect(content().bytes(bytes));
    }

    // ---- 완료 기준 2: 바꾸면 새 주소, 옛 파일 삭제 ----

    @Test
    @DisplayName("사진을 바꾸면 새 주소가 오고 옛 파일은 저장소에서 지워져 옛 주소는 열리지 않는다")
    void 사진을_바꾸면_새_주소가_오고_옛_파일은_지워진다() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner);

        String oldUrl = upload(owner, map, image("a.jpg", new byte[]{1, 2, 3}));
        assertThat(fileOf(oldUrl)).exists();

        String newUrl = upload(owner, map, image("b.png", new byte[]{4, 5, 6}));

        assertThat(newUrl).isNotEqualTo(oldUrl).endsWith(".png");
        assertThat(fileOf(newUrl)).exists();
        assertThat(fileOf(oldUrl)).doesNotExist();
        mockMvc.perform(get(MAP_API).header("Authorization", bearer(owner)))
                .andExpect(jsonPath(item(map) + ".thumbnailUrl", contains(newUrl)));
        mockMvc.perform(get(oldUrl).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("FILE400-8"));
    }

    // ---- 완료 기준 3: 지우면 null·파일 삭제, 지도 삭제도 파일 삭제 ----

    @Test
    @DisplayName("사진을 지우면 응답·두 목록의 thumbnailUrl이 null이고 파일이 지워진다")
    void 사진을_지우면_thumbnailUrl이_null이고_파일이_지워진다() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("내 지도", owner);
        String url = upload(owner, map, image("a.jpg", new byte[]{1, 2, 3}));

        mockMvc.perform(delete(MAP_API + "/" + map.getId() + "/thumbnail").header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()))
                .andExpect(jsonPath("$.result", hasKey("thumbnailUrl")))
                .andExpect(jsonPath("$.result.thumbnailUrl").value(nullValue()));

        assertThat(fileOf(url)).doesNotExist();
        mockMvc.perform(get(MAP_API).header("Authorization", bearer(owner)))
                .andExpect(jsonPath(item(map) + ".thumbnailUrl", contains((Object) null)));
        mockMvc.perform(get(MAP_API + "/owners/" + owner.getId() + "/maps").header("Authorization", bearer(owner)))
                .andExpect(jsonPath(item(map) + ".thumbnailUrl", contains((Object) null)));
    }

    @Test
    @DisplayName("지도를 지우면 대표 사진 파일도 지워진다")
    void 지도를_지우면_썸네일_파일도_지워진다() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("지울 지도", owner);
        String url = upload(owner, map, image("a.jpg", new byte[]{1, 2, 3}));

        mockMvc.perform(delete(MAP_API + "/" + map.getId()).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));

        assertThat(mapRepository.findById(map.getId())).isEmpty();
        assertThat(fileOf(url)).doesNotExist();
    }

    // ---- 완료 기준 4: 소유자 아닌 멤버 거절 ----

    @Test
    @DisplayName("ALL 권한 멤버도 올리기·지우기는 MAP400-3으로 거절되고 파일·사진 주소는 그대로다")
    void ALL_권한_멤버도_올리기는_MAP400_3으로_거절된다() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map map = saveMap("지도", owner);
        addMember(map, member, MapAuthority.ALL);
        String url = upload(owner, map, image("a.jpg", new byte[]{1, 2, 3}));
        long filesBefore = fileCount();

        mockMvc.perform(multipart(HttpMethod.PUT, MAP_API + "/" + map.getId() + "/thumbnail")
                        .file(image("b.jpg", new byte[]{9}))
                        .header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-3"));
        mockMvc.perform(delete(MAP_API + "/" + map.getId() + "/thumbnail").header("Authorization", bearer(member)))
                .andExpect(jsonPath("$.isSuccess").value(false))
                .andExpect(jsonPath("$.code").value("MAP400-3"));

        assertThat(fileCount()).isEqualTo(filesBefore);
        assertThat(fileOf(url)).exists();
        mockMvc.perform(get(MAP_API).header("Authorization", bearer(member)))
                .andExpect(jsonPath(item(map) + ".thumbnailUrl", contains(url)));
    }

    @Test
    @DisplayName("토큰 없이 올리면 HTTP 401 USER400-4")
    void 토큰_없이_올리면_401() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("지도", owner);

        mockMvc.perform(multipart(HttpMethod.PUT, MAP_API + "/" + map.getId() + "/thumbnail")
                        .file(image("a.jpg", new byte[]{1})))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("USER400-4"));
    }

    // ---- 완료 기준 5: 형식 오류 코드 ----

    @Test
    @DisplayName("허용되지 않은 형식 FILE400-5, 확장자 없음 FILE400-6, 이미지 파트 없음 FILE400-3")
    void 파일_형식_오류_코드() throws Exception {
        User owner = saveUser("owner");
        Map map = saveMap("지도", owner);
        String path = MAP_API + "/" + map.getId() + "/thumbnail";
        long filesBefore = fileCount();

        mockMvc.perform(multipart(HttpMethod.PUT, path).file(image("note.txt", new byte[]{1}))
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.code").value("FILE400-5"));
        mockMvc.perform(multipart(HttpMethod.PUT, path).file(image("noext", new byte[]{1}))
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.code").value("FILE400-6"));
        mockMvc.perform(multipart(HttpMethod.PUT, path).param("dummy", "1")
                        .header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.code").value("FILE400-3"));

        assertThat(fileCount()).isEqualTo(filesBefore);
    }

    // ---- 완료 기준 6: 소유자 지도 목록에도 thumbnailUrl ----

    @Test
    @DisplayName("소유자 지도 목록은 thumbnailUrl 키가 있고, 찾기를 켠 지도는 사진 주소·사진 없는 지도는 null이다(#221, #209의 null 해제). 내 지도 목록도 사진 없는 지도만 null이다")
    void 소유자_지도_목록에도_thumbnailUrl_키가_있다() throws Exception {
        User owner = saveUser("owner");
        User viewer = saveUser("viewer");
        Map withPhoto = saveMap("사진 지도", owner);
        Map withoutPhoto = saveMap("사진 없는 지도", owner);
        String url = upload(owner, withPhoto, image("a.webp", new byte[]{1, 2}));

        mockMvc.perform(get(MAP_API + "/owners/" + owner.getId() + "/maps").header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                // #221: 찾기를 켠 지도만 이 목록에 나오므로 사진 주소를 준다(#209에서는 null)
                .andExpect(jsonPath(item(withPhoto) + ".thumbnailUrl", contains(url)))
                .andExpect(jsonPath(item(withoutPhoto) + ".thumbnailUrl", contains((Object) null)))
                .andExpect(jsonPath("$.result.maps[0]", hasKey("thumbnailUrl")))
                .andExpect(jsonPath("$.result.maps[1]", hasKey("thumbnailUrl")))
                // 기존 필드 유지
                .andExpect(jsonPath(item(withPhoto) + ".joined", contains(false)))
                .andExpect(jsonPath(item(withPhoto) + ".requestStatus", contains("NONE")));

        mockMvc.perform(get(MAP_API).header("Authorization", bearer(owner)))
                .andExpect(jsonPath(item(withPhoto) + ".thumbnailUrl", contains(url)))
                .andExpect(jsonPath(item(withoutPhoto) + ".thumbnailUrl", contains((Object) null)))
                .andExpect(jsonPath("$.result.maps[0]", hasKey("thumbnailUrl")))
                // 기존 필드 유지
                .andExpect(jsonPath(item(withPhoto) + ".host", contains(true)))
                .andExpect(jsonPath(item(withPhoto) + ".myAuthority", contains("ALL")))
                .andExpect(jsonPath(item(withPhoto) + ".nickname", contains(owner.getNickname())));
    }

    // ---- #209 → #221: 남의 지도 목록은 찾기를 켠 지도만 나오고 그 지도의 사진 주소를 준다. 꺼진 지도는 목록·사진 주소 모두 없음 ----

    @Test
    @DisplayName("#209→#221 소유자 지도 목록(GET /api/map/owners/{ownerId}/maps)은 찾기를 켠 지도의 사진 주소를 주고, 꺼진 지도는 사진이 있어도 목록에 없다 (다른 사람·본인 조회 모두)")
    void 소유자_지도_목록은_켠_지도만_사진_주소를_준다() throws Exception {
        User owner = saveUser("owner");
        User viewer = saveUser("viewer");
        Map withPhoto = saveMap("사진 지도", owner);
        String url = upload(owner, withPhoto, image("a.jpg", new byte[]{1, 2, 3}));
        Map hidden = saveMap("꺼진 사진 지도", owner);
        String hiddenUrl = upload(owner, hidden, image("b.jpg", new byte[]{4, 5, 6}));
        mapRepository.findById(hidden.getId()).ifPresent(m -> {
            m.updateDiscoverable(false);
            mapRepository.save(m);
        });

        for (User who : List.of(viewer, owner)) {
            String body = mockMvc.perform(get(MAP_API + "/owners/" + owner.getId() + "/maps")
                            .header("Authorization", bearer(who)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isSuccess").value(true))
                    .andExpect(jsonPath("$.result.maps[0]", hasKey("thumbnailUrl")))
                    .andExpect(jsonPath(item(withPhoto) + ".thumbnailUrl", contains(url)))
                    // 기존 필드 유지
                    .andExpect(jsonPath(item(withPhoto) + ".title", contains("사진 지도")))
                    .andExpect(jsonPath(item(withPhoto) + ".joined", contains(who == owner)))
                    .andExpect(jsonPath(item(withPhoto) + ".requestStatus", contains("NONE")))
                    .andReturn().getResponse().getContentAsString();
            // 꺼진 지도는 목록에 없으므로 그 사진 주소도 나가지 않는다
            assertThat(body).contains(url).doesNotContain(hiddenUrl).doesNotContain("꺼진 사진 지도");
        }
    }

    @Test
    @DisplayName("#209 같은 지도라도 내 지도 목록(GET /api/map)의 thumbnailUrl은 지금처럼 사진 주소가 온다")
    void 내_지도_목록은_사진_주소가_그대로_온다() throws Exception {
        User owner = saveUser("owner");
        User member = saveUser("member");
        Map withPhoto = saveMap("사진 지도", owner);
        addMember(withPhoto, member, MapAuthority.READ);
        String url = upload(owner, withPhoto, image("a.jpg", new byte[]{1, 2, 3}));

        for (User who : List.of(owner, member)) {
            mockMvc.perform(get(MAP_API).header("Authorization", bearer(who)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(item(withPhoto) + ".thumbnailUrl", contains(url)));
        }
    }

    // ---- 제약: N+1 금지 ----

    @Test
    @DisplayName("내 지도 목록(GET /api/map)의 쿼리 수는 지도 수와 무관하다")
    void 내_지도_목록_쿼리_수는_지도_수와_무관하다() throws Exception {
        User one = saveUser("one");
        User three = saveUser("three");
        for (int i = 0; i < 3; i++) {
            Map map = saveMap("남의 지도 " + i, saveUser("o" + i));
            addMember(map, three, MapAuthority.READ);
            if (i == 0) {
                addMember(map, one, MapAuthority.READ);
            }
        }

        long forOne = queryCount(one, MAP_API);
        long forThree = queryCount(three, MAP_API);

        assertThat(forThree).as("지도 1개 %d번, 3개 %d번", forOne, forThree).isEqualTo(forOne);
    }

    @Test
    @DisplayName("소유자 지도 목록의 쿼리 수는 지도 수와 무관하다")
    void 소유자_지도_목록_쿼리_수는_지도_수와_무관하다() throws Exception {
        User viewer = saveUser("viewer");
        User ownerOne = saveUser("ownerOne");
        User ownerThree = saveUser("ownerThree");
        saveMap("지도", ownerOne);
        for (int i = 0; i < 3; i++) {
            saveMap("지도 " + i, ownerThree);
        }

        long forOne = queryCount(viewer, MAP_API + "/owners/" + ownerOne.getId() + "/maps");
        long forThree = queryCount(viewer, MAP_API + "/owners/" + ownerThree.getId() + "/maps");

        assertThat(forThree).as("지도 1개 %d번, 3개 %d번", forOne, forThree).isEqualTo(forOne);
    }

    // ---- 도움 함수 ----

    private long queryCount(User viewer, String uri) throws Exception {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        statistics.clear();
        mockMvc.perform(get(uri).header("Authorization", bearer(viewer)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true));
        return statistics.getPrepareStatementCount();
    }

    private String upload(User user, Map map, MockMultipartFile file) throws Exception {
        MvcResult result = mockMvc.perform(multipart(HttpMethod.PUT, MAP_API + "/" + map.getId() + "/thumbnail")
                        .file(file)
                        .header("Authorization", bearer(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isSuccess").value(true))
                .andExpect(jsonPath("$.result.mapId").value(map.getId()))
                .andExpect(jsonPath("$.result.thumbnailUrl", startsWith(BASE_URL + "/map_")))
                .andReturn();
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return body.get("result").get("thumbnailUrl").asText();
    }

    private static MockMultipartFile image(String filename, byte[] bytes) {
        return new MockMultipartFile("image", filename, "image/jpeg", bytes);
    }

    private static Path fileOf(String url) {
        return UPLOAD_DIR.resolve(url.substring(url.lastIndexOf('/') + 1));
    }

    private static long fileCount() throws IOException {
        try (var files = Files.list(UPLOAD_DIR)) {
            return files.count();
        }
    }

    private String item(Map map) {
        return "$.result.maps[?(@.mapId == " + map.getId() + ")]";
    }

    private String bearer(User user) {
        return "Bearer " + jwtTokenProvider.generateToken(user.getId(), List.of("ROLE_USER")).getAccessToken();
    }

    private User saveUser(String name) {
        User user = userRepository.save(User.builder()
                .nickname(name + "-" + suffix)
                .email(name + "-" + suffix + "@test.local")
                .roleName(RoleType.ROLE_USER)
                .customImageType(ImageType.DUCK)
                .build());
        userIds.add(user.getId());
        return user;
    }

    private Map saveMap(String title, User owner) {
        Map map = Map.builder()
                .title(title)
                .description("설명")
                .default_authority(MapAuthority.READ)
                .discoverable(true) // #221: 남의 지도 목록에는 찾기를 켠 지도만 나온다
                .build();
        map.getParticipations().add(MapParticipation.builder()
                .map(map).user(owner).role(MapRole.OWNER).authority(MapAuthority.ALL).build());
        Map saved = mapRepository.save(map);
        mapIds.add(0, saved.getId());
        return saved;
    }

    private void addMember(Map map, User member, MapAuthority authority) {
        mapParticipationRepository.save(MapParticipation.builder()
                .map(map).user(member).role(MapRole.MEMBER).authority(authority).build());
    }
}
