package com.eatall.backend.web.dto;

import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.ProfileImageType;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.MutablePropertyValues;
import org.springframework.web.bind.WebDataBinder;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PATCH /api/user/profile-image 는 @ModelAttribute 로 쿼리·폼 값을 받는다.
 * setter가 없으면 값이 비어 USER400-5로 거절되던 문제(#138)의 회귀 테스트.
 */
@DisplayName("프로필 이미지 변경 요청 바인딩")
class 프로필_이미지_요청_바인딩_테스트 {

    private UserRequestDTO.UpdateProfileImage bind(MutablePropertyValues values) {
        UserRequestDTO.UpdateProfileImage target = new UserRequestDTO.UpdateProfileImage();
        WebDataBinder binder = new WebDataBinder(target, "requestDto");
        binder.bind(values);
        assertThat(binder.getBindingResult().hasErrors()).isFalse();
        return target;
    }

    @Test
    @DisplayName("imageSource=CUSTOM, customImageType=LION 이 그대로 채워진다")
    void customImage() {
        MutablePropertyValues values = new MutablePropertyValues();
        values.add("imageSource", "CUSTOM");
        values.add("customImageType", "LION");

        UserRequestDTO.UpdateProfileImage dto = bind(values);

        assertThat(dto.getImageSource()).isEqualTo(ProfileImageType.CUSTOM);
        assertThat(dto.getCustomImageType()).isEqualTo(ImageType.LION);
    }

    @Test
    @DisplayName("imageSource=UPLOADED 만 보내면 customImageType 은 비어 있다")
    void uploadedImage() {
        MutablePropertyValues values = new MutablePropertyValues();
        values.add("imageSource", "UPLOADED");

        UserRequestDTO.UpdateProfileImage dto = bind(values);

        assertThat(dto.getImageSource()).isEqualTo(ProfileImageType.UPLOADED);
        assertThat(dto.getCustomImageType()).isNull();
    }
}
