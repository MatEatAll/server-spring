package com.eatall.backend.service;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.GroupCategory;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.PlaceCategory;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class MapServiceTest {
    @Autowired
    private MapService mapService;

    @Autowired
    private UserRepository userRepository;

    @DisplayName("지도 생성")
    @Test
    void 지도_생성_테스트() {
        // given
        User user = userRepository.save(User.builder()
                .email("test@email.com")
                .nickname("test-user")
                .provider(SocialType.KAKAO)
                .build());

        MapRequestDTO.Create requestDto = MapRequestDTO.Create.builder()
                .title("지도 제목")
                .description("테스트용 지도를 생성했습니다.")
                .groupCategory(GroupCategory.FAMILY)
                .locationCategory(PlaceCategory.SCHOOL)
                .defaultAuthority(MapAuthority.ALL)
                .build();

//        // when
//        MapResponseDTO.Create responseDto;
//        responseDto = mapService.createMap(user.getId(), requestDto);

        // then
        Long expectedUserId = user.getId();
        String expectedTitle = "지도 제목";

//        Assertions.assertNotNull(responseDto.getMapId(), "지도 id가 null입니다");
//        Assertions.assertEquals(expectedTitle, responseDto.getTitle());
//        Assertions.assertEquals(expectedUserId, responseDto.getCreateUserId());
    }
}