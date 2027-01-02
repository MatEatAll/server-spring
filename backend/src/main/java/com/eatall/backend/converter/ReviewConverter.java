package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.ReviewQuestion;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.domain.mapping.ReviewAnswer;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;

import java.util.List;
import java.util.stream.Collectors;

public class ReviewConverter {

    /** 등록 응답. 등록한 사람이 곧 작성자라 답을 모두 넣는다 (#229) */
    public static ReviewResponseDTO.Create toCreateDTO(Review review,
                                                       List<ReviewCategory> categories,
                                                       List<ReviewPicture> pictures,
                                                       List<ReviewAnswer> answers) {
        return ReviewResponseDTO.Create.builder()
                .reviewId(review.getId())
                .markerId(review.getMarker().getId())
                .content(contentOf(review))
                .liked(review.getLiked())
                .disliked(review.getDisliked())
                .tags(extractTags(categories))
                .imageUrls(extractImageUrls(pictures))
                .createdAt(review.getCreatedAt())
                .answers(toAnswerDTOs(answers, true))
                .build();
    }

    /**
     * 리뷰 응답(단건·마커별 목록·내 리뷰·수정). viewerId는 지금 보는 사람(로그인 사용자) id다.
     * TASTE·SERVICE 답은 viewerId가 리뷰 작성자 id와 같을 때만 넣는다(작성자가 탈퇴한 리뷰·viewerId null이면 아무에게도 안 나감, #229).
     */
    public static ReviewResponseDTO.Info toInfoDTO(Review review,
                                                   List<ReviewCategory> categories,
                                                   List<ReviewPicture> pictures,
                                                   List<ReviewAnswer> answers,
                                                   Long viewerId) {
        boolean viewerIsAuthor = review.getUser() != null && viewerId != null && viewerId.equals(review.getUser().getId());
        return ReviewResponseDTO.Info.builder()
                .reviewId(review.getId())
                .markerId(review.getMarker().getId())
                .markerName(review.getMarker().getName())
                .userId(review.getUser() != null ? review.getUser().getId() : null)
                .userNickname(review.getUser() != null ? review.getUser().getNickname() : UserConstant.WITHDRAWN_USER_NICKNAME)
                .content(contentOf(review))
                .liked(review.getLiked())
                .disliked(review.getDisliked())
                .tags(extractTags(categories))
                .imageUrls(extractImageUrls(pictures))
                .createdAt(review.getCreatedAt())
                .updatedAt(review.getUpdatedAt())
                .profileImage(review.getUser() != null ? UserConverter.toProfileImageInfo(review.getUser()) : null)
                .answers(toAnswerDTOs(answers, viewerIsAuthor))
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

    // 응답 content는 null 대신 "" (#229, 글 없이 저장한 리뷰)
    private static String contentOf(Review review) {
        return review.getContent() == null ? "" : review.getContent();
    }

    // 답 목록 → 응답. 항상 배열(없으면 []), 질문 목록 순(목록 밖 옛 질문은 뒤에 이름 순), 작성자가 아니면 TASTE·SERVICE 제외
    private static List<ReviewResponseDTO.Answer> toAnswerDTOs(List<ReviewAnswer> answers, boolean viewerIsAuthor) {
        if (answers == null || answers.isEmpty()) {
            return List.of();
        }
        return answers.stream()
                .filter(a -> a.getQuestion() != null && (viewerIsAuthor || !ReviewQuestion.OWNER_ONLY_QUESTIONS.contains(a.getQuestion())))
                .sorted(java.util.Comparator.comparing(ReviewAnswer::getQuestion, ReviewQuestion.RESPONSE_ORDER))
                .map(a -> ReviewResponseDTO.Answer.builder()
                        .question(a.getQuestion())
                        .answer(a.getAnswer())
                        .build())
                .collect(Collectors.toList());
    }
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