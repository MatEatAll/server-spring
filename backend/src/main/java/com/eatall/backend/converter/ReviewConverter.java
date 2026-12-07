package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;

import java.util.List;
import java.util.stream.Collectors;

public class ReviewConverter {

    public static ReviewResponseDTO.Create toCreateDTO(Review review,
                                                       List<ReviewCategory> categories,
                                                       List<ReviewPicture> pictures) {
        return ReviewResponseDTO.Create.builder()
                .reviewId(review.getId())
                .markerId(review.getMarker().getId())
                .content(review.getContent())
                .liked(review.getLiked())
                .disliked(review.getDisliked())
                .tags(extractTags(categories))
                .imageUrls(extractImageUrls(pictures))
                .createdAt(review.getCreatedAt())
                .build();
    }

    public static ReviewResponseDTO.Info toInfoDTO(Review review,
                                                   List<ReviewCategory> categories,
                                                   List<ReviewPicture> pictures) {
        return ReviewResponseDTO.Info.builder()
                .reviewId(review.getId())
                .markerId(review.getMarker().getId())
                .markerName(review.getMarker().getName())
                .userId(review.getUser() != null ? review.getUser().getId() : null)
                .userNickname(review.getUser() != null ? review.getUser().getNickname() : UserConstant.WITHDRAWN_USER_NICKNAME)
                .content(review.getContent())
                .liked(review.getLiked())
                .disliked(review.getDisliked())
                .tags(extractTags(categories))
                .imageUrls(extractImageUrls(pictures))
                .createdAt(review.getCreatedAt())
                .updatedAt(review.getUpdatedAt())
                .profileImage(review.getUser() != null ? UserConverter.toProfileImageInfo(review.getUser()) : null)
                .build();
    }

    public static ReviewResponseDTO.MarkerReviews toMarkerReviewsDTO(Long markerId,
                                                                     String markerName,
                                                                     Long totalReviews,
                                                                     List<ReviewResponseDTO.Info> reviews) {
        return ReviewResponseDTO.MarkerReviews.builder()
                .markerId(markerId)
                .markerName(markerName)
                .totalReviews(totalReviews)
                .reviews(reviews)
                .build();
    }

    // 헬퍼 메서드 //
    private static List<ReviewTag> extractTags(List<ReviewCategory> categories) {
        return categories.stream()
                .map(ReviewCategory::getTag)
                .filter(tag -> tag != null) // nullable이므로 null 제외
                .collect(Collectors.toList());
    }

    private static List<String> extractImageUrls(List<ReviewPicture> pictures) {
        return pictures.stream()
                .map(ReviewPicture::getPicture)
                .filter(url -> url != null && !url.trim().isEmpty())
                .collect(Collectors.toList());
    }
}