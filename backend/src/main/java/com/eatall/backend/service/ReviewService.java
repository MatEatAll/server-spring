package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MarkerExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.ReviewExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.ReviewConverter;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.*;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import com.eatall.backend.service.validator.MapValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    private final MarkerRepository markerRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewCategoryRepository reviewCategoryRepository;
    private final ReviewPictureRepository reviewPictureRepository;
    private final UserRepository userRepository;
    private final FileService fileService;
    private final FcmService fcmService;
    private final MapValidator mapValidator;

    // 리뷰 생성
    @Transactional
    public ReviewResponseDTO.Create createReview(ReviewRequestDTO.Create request) {
        log.info("[ReviewService - createReview] - 리뷰 생성 시작: 마커 ID {}", request.getMarkerId());
        // 현재 사용자 조회
        User currentUser = getCurrentUser();

        // 일반 사용자만 리뷰 생성 가능하도록 검증
        validateUserRoleForReviewCreation(currentUser);

        // 마커 및 지도 참여 정보 조회 & 권한 검증
        MarkerWithParticipationDto markerResult = getMarkerAndValidateParticipation(request.getMarkerId(), currentUser);
        Marker marker = markerResult.getMarker();

        // 리뷰 엔티티 생성 및 저장
        Review review = Review.builder()
                .marker(marker)
                .user(currentUser)
                .content(request.getContent())
                .liked(request.getLiked())
                .disliked(request.getDisliked())
                .build();

        // 이미지 URL → ReviewPicture 생성 후 연동 (cascade로 함께 저장)
        if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
            for (String url : request.getImageUrls()) {
                ReviewPicture pic = ReviewPicture.builder()
                        .picture(url)
                        .build();
                review.addPicture(pic); // ← 여기서 FK 세팅 + 컬렉션 추가
            }
        }

        Review savedReview = reviewRepository.save(review);
        log.info("[ReviewService - createReview] - 리뷰 생성 완료: ID {}", savedReview.getId());

        // 태그 저장 (별도 연동 구조 동일)
        List<ReviewCategory> savedCategories = List.of();
        if (request.getTags() != null && !request.getTags().isEmpty()) {
            List<ReviewCategory> categories = request.getTags().stream()
                    .map(tag -> ReviewCategory.builder()
                            .review(savedReview)
                            .tag(tag)
                            .build())
                    .collect(Collectors.toList());
            savedCategories = reviewCategoryRepository.saveAll(categories);
        }

        fcmService.sendToMapMembers(
                NotificationType.REVIEW_CREATED,
                marker.getMap().getId(),
                currentUser.getId(),
                currentUser.getNickname(),
                marker.getName(),
                savedReview.getId()
        );

        // pictures는 savedReview.getPictures() 에 이미 들어있음
        return ReviewConverter.toCreateDTO(savedReview, savedCategories, savedReview.getPictures());
    }

    // 리뷰 상세 조회
    public ReviewResponseDTO.Info getReview(Long reviewId) {
        User currentUser = getCurrentUser();
        // 1. 리뷰 및 참여 정보 조회 & 검증
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review review = reviewResult.getReview();

        // 2. 관련 데이터 조회
        List<ReviewCategory> categories = reviewCategoryRepository.findByReviewId(reviewId);
        List<ReviewPicture> pictures = reviewPictureRepository.findByReviewIdOrderById(reviewId);

        log.debug("[ReviewService - getReview] - 리뷰 조회 완료: 카테고리 {} 개, 사진 {} 개",
                categories.size(), pictures.size());

        return ReviewConverter.toInfoDTO(review, categories, pictures);
    }

    // 마커별 리뷰 목록 조회
    public ReviewResponseDTO.MarkerReviews getReviewsByMarker(Long markerId) {
        User currentUser = getCurrentUser();
        // 1. 마커 및 참여 정보 조회 & 권한 검증
        MarkerWithParticipationDto markerResult = getMarkerAndValidateParticipation(markerId, currentUser);
        Marker marker = markerResult.getMarker();

        // 2. 마커의 리뷰 목록 조회
        List<Review> reviews = reviewRepository.findByMarkerIdOrderByCreatedAtDesc(markerId);
        Long totalReviews = reviewRepository.countByMarkerId(markerId);
        // 3. 각 리뷰의 카테고리와 사진 조회
        List<ReviewResponseDTO.Info> reviewInfos = convertReviewsToInfoDTOs(reviews);

        log.info("[ReviewService - getReviewsByMarker] - 마커별 리뷰 조회 완료: {} 개", reviewInfos.size());
        return ReviewConverter.toMarkerReviewsDTO(markerId, marker.getName(), totalReviews, reviewInfos);
    }

    // 내 리뷰 목록 조회
    public List<ReviewResponseDTO.Info> getMyReviews() {
        User currentUser = getCurrentUser();
        // 1. 내 리뷰 목록 조회
        List<Review> reviews = reviewRepository.findByUserIdOrderByCreatedAtDesc(currentUser.getId());
        // 2. 각 리뷰의 카테고리와 사진 조회
        List<ReviewResponseDTO.Info> reviewInfos = convertReviewsToInfoDTOs(reviews);

        log.info("[ReviewService - getMyReviews] - 내 리뷰 조회 완료: {} 개", reviewInfos.size());
        return reviewInfos;
    }

    // 리뷰 수정
    @Transactional
    public ReviewResponseDTO.Info updateReview(Long reviewId, ReviewRequestDTO.Update request) {
        // 권한 검증 + 원본 로딩
        User currentUser = getCurrentUser();
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review original = reviewResult.getReview();

        // 작성자 검증
        if (!original.getUser().getId().equals(currentUser.getId())) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND);
        }

        // 기존 이미지 파일들 삭제 (추가)
        List<ReviewPicture> oldPictures = original.getPictures();
        for (ReviewPicture pic : oldPictures) {
            String filename = extractFilenameFromUrl(pic.getPicture());
            fileService.deleteFile(filename); // 실제 파일 삭제
        }

        // 본문/선호 플래그 수정 (변경 감지)
        original.update(request.getContent(), request.getLiked(), request.getDisliked());

        // 3) 이미지 재구성 (컬렉션 기반, orphanRemoval=true로 reviewPicture 자동 삭제/삽입)
        original.clearPictures();

        if (request.getImageUrls() != null && !request.getImageUrls().isEmpty()) {
            for (String url : request.getImageUrls()) {
                ReviewPicture pic = ReviewPicture.builder()
                        .picture(url)
                        .build();
                original.addPicture(pic);
            }
        }

        // 4) 태그 재구성 (기존 로직 유지)
        reviewCategoryRepository.deleteByReviewId(reviewId);
        List<ReviewCategory> newCategories = List.of();
        if (request.getTags() != null && !request.getTags().isEmpty()) {
            List<ReviewCategory> categories = request.getTags().stream()
                    .map(tag -> ReviewCategory.builder()
                            .review(original)   // ← 원본에 연결
                            .tag(tag)
                            .build())
                    .collect(Collectors.toList());
            newCategories = reviewCategoryRepository.saveAll(categories);
        }

        log.info("[ReviewService - updateReview] - 리뷰 수정 완료: ID {}", reviewId);
        return ReviewConverter.toInfoDTO(original, newCategories, original.getPictures());
    }

    // 리뷰 삭제
    @Transactional
    public void deleteReview(Long reviewId) {
        // 1. 권한 확인
        User currentUser = getCurrentUser();
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review review = reviewResult.getReview();

        if (!review.getUser().getId().equals(currentUser.getId())) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND);
        }

        // 실제 파일 삭제
        List<ReviewPicture> pictures = review.getPictures();
        for (ReviewPicture pic : pictures) {
            String filename = extractFilenameFromUrl(pic.getPicture());
            fileService.deleteFile(filename);
        }

        // 자식 엔티티 (ReviewPictures, ReviewCategories) 정리 (orphanRemoval = true)
        review.clearPictures();
        review.clearCategories();

        // 부모 삭제 (Review)
        reviewRepository.delete(review);
        log.info("[ReviewService - deleteReview] - 리뷰 삭제 완료: ID {}", reviewId);
    }

    // 헬퍼 메서드 //
    private User getCurrentUser() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
    }

    // 리뷰와 지도 참여 정보 동시 조회
    private ReviewWithParticipationDto getReviewWithParticipation(Long reviewId, Long userId) {
        return reviewRepository.findByIdWithUserParticipation(reviewId, userId)
                .orElseThrow(() -> new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND));
    }

    // 마커와 지도 참여 정보 동시 조회
    private MarkerWithParticipationDto getMarkerWithParticipation(Long markerId, Long userId) {
        return markerRepository.findActiveByIdWithUserParticipation(markerId, userId)
                .orElseThrow(() -> new MarkerExceptionHandler(ErrorStatus.MARKER_NOT_FOUND));
    }

    // 리뷰 조회 및 지도 참여 검증 (헬퍼)
    private ReviewWithParticipationDto getReviewAndValidateParticipation(Long reviewId, User user) {
        ReviewWithParticipationDto reviewResult = getReviewWithParticipation(reviewId, user.getId());
        mapValidator.validateMapParticipation(reviewResult.getParticipation());
        return reviewResult;
    }

    // 마커 조회 및 지도 참여 검증 (헬퍼)
    private MarkerWithParticipationDto getMarkerAndValidateParticipation(Long markerId, User user) {
        MarkerWithParticipationDto markerResult = getMarkerWithParticipation(markerId, user.getId());
        mapValidator.validateMapParticipation(markerResult.getParticipation());
        return markerResult;
    }

    // Repository에 접근하기 때문에 Converter의 경계를 위반한다고 판단함. 따라서 헬퍼 메서드로 뺌
    private List<ReviewResponseDTO.Info> convertReviewsToInfoDTOs(List<Review> reviews) {
        List<Long> reviewIds = reviews.stream()
                .map(Review::getId)
                .toList();

        List<ReviewCategory> categories =
                reviewCategoryRepository.findByReviewIdIn(reviewIds);

        List<ReviewPicture> pictures =
                reviewPictureRepository.findByReviewIdIn(reviewIds);
// 3. reviewId 기준으로 그룹핑 (핵심)
        Map<Long, List<ReviewCategory>> categoryMap =
                categories.stream()
                        .collect(Collectors.groupingBy(c -> c.getReview().getId()));

        Map<Long, List<ReviewPicture>> pictureMap =
                pictures.stream()
                        .collect(Collectors.groupingBy(p -> p.getReview().getId()));

        // 4. DTO 변환
        return reviews.stream()
                .map(review -> {
                    List<ReviewCategory> reviewCategories =
                            categoryMap.getOrDefault(review.getId(), List.of());

                    List<ReviewPicture> reviewPictures =
                            pictureMap.getOrDefault(review.getId(), List.of());

                    return ReviewConverter.toInfoDTO(
                            review,
                            reviewCategories,
                            reviewPictures
                    );
                })
                .toList();
        //        return reviews.stream()
//                .map(review -> {
//                    List<ReviewCategory> categories = reviewCategoryRepository.findByReviewId(review.getId());
//                    List<ReviewPicture> pictures = reviewPictureRepository.findByReviewIdOrderById(review.getId());
//                    return ReviewConverter.toInfoDTO(review, categories, pictures);
//                })
//                .collect(Collectors.toList());
    }

    /**
     * 리뷰 생성 시 사용자 역할 검증
     * 일반 사용자 (ROLE_USER)만 리뷰 생성 가능
     * @param user
     */
    private void validateUserRoleForReviewCreation(User user) {
        if (user.getRoleName() != RoleType.ROLE_USER) {
            log.warn("[ReviewService - validateUserRoleForMarkerCreation] 리뷰 생성 권한 없음 - 사용자: {} ({})",
                    user.getNickname(), user.getRoleName());
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_CREATE_FORBIDDEN);
        }
    }

    //
    private String extractFilenameFromUrl(String imageUrl) {
        return imageUrl.substring(imageUrl.lastIndexOf("/") + 1);
    }
}
