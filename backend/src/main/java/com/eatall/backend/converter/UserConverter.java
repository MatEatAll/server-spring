package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;

public class UserConverter {
    public static UserResponseDTO.ProfileImage toProfileImage(User user) {
        return UserResponseDTO.ProfileImage.builder()
                .id(user.getId())
                .profileImageUrl(user.getProfileImage())
                .customImageType(user.getCustomImageType())
                .build();
    }
}
