package com.eatall.backend.service;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import jakarta.transaction.Transactional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class UserSearchTest {
    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserService userService;

    @Test
    void 닉네임_검색시_일치하는_유저_반환() {
        // given
        userRepository.saveAll(List.of(
                User.builder().nickname("훈1").email("hoon1@test.com").profile_image("hoon1.jpg").provider(SocialType.KAKAO).build(),
                User.builder().nickname("훈12").email("hoon2@test.com").profile_image("hoon2.jpg").provider(SocialType.KAKAO).build(),
                User.builder().nickname("훈123").email("hoon3@test.com").profile_image("hoon3.jpg").provider(SocialType.KAKAO).build(),
                User.builder().nickname("1훈").email("hun4@test.com").profile_image("hoon4.jpg").provider(SocialType.KAKAO).build(),
                User.builder().nickname("12훈").email("hun5@test.com").profile_image("hoon5.jpg").provider(SocialType.KAKAO).build(),
                User.builder().nickname("123훈").email("hun6@test.com").profile_image("hoon6.jpg").provider(SocialType.KAKAO).build()
        ));

        // when
        UserResponseDTO.Search responseDto = userService.searchUsers("훈");

        // then
        assertThat(responseDto.getUserInfoList()).hasSize(6); // 유사한 닉네임 전부 검색되는지 검증

        List<String> resultNicknames = responseDto.getUserInfoList().stream()
                .map(UserResponseDTO.Search.SearchUserInfo::getNickname)
                .collect(Collectors.toList());


        assertThat(resultNicknames) // 유사한 닉네임들이 전부 결과 리스트에 포함되는지 검증
                .containsExactlyInAnyOrder("훈1", "훈12", "훈123", "1훈", "12훈", "123훈");
    }
}