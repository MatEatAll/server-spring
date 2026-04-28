package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ProfileImageType;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;

public class UserConverter {
    public static UserResponseDTO.ProfileImage toProfileImage(User user) {
        return UserResponseDTO.ProfileImage.builder()
                .id(user.getId())
                .imageSource(resolveImageSource(user))
                .profileImageUrl(user.getProfileImage())
                .customImageType(user.getCustomImageType())
                .build();
    }

    public static UserResponseDTO.ProfileImageInfo toProfileImageInfo(User user) {
        return UserResponseDTO.ProfileImageInfo.builder()
                .imageSource(resolveImageSource(user))
                .profileImageUrl(user.getProfileImage())
                .customImageType(user.getCustomImageType())
                .build();
    }

    private static ProfileImageType resolveImageSource(User user) {
        if (user.getCustomImageType() != null) {
            return ProfileImageType.CUSTOM;
        }

        if (user.getProfileImage() != null) {
            return ProfileImageType.UPLOADED;
        }

        return null;
    }
}
