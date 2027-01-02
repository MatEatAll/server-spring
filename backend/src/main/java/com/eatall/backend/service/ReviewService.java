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
import com.eatall.backend.domain.mapping.ReviewAnswer;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReviewService {

    // 리뷰당 사진 최대 장수 (남길 기존 사진 + 새 사진). 새 사진을 보낼 때만 검사한다 (#135)
    public static final int MAX_REVIEW_IMAGES = 10;

    private final MarkerRepository markerRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewCategoryRepository reviewCategoryRepository;
    private final ReviewPictureRepository reviewPictureRepository;
    private final ReviewAnswerRepository reviewAnswerRepository;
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

        // 리뷰 작성 권한: 지도 권한 EDIT·ALL (READ는 MAP400-2, #190)
        mapValidator.validateMapWriteAuthority(markerResult.getParticipation());

        // 선택형 답 검사 (#229): 권한 검사 뒤, DB 쓰기 전. 하나라도 걸리면 리뷰 전체를 저장하지 않는다
        List<ReviewAnswerRules.Pair> answers = validateAnswers(request.getAnswers(), java.util.Map.of(), null, currentUser.getId());

        // 글·답(EAT_WAY·SEAT 제외)·사진이 모두 없으면 거절 (#229, VALIDATION400-2)
        long pictureCount = request.getImageUrls() == null ? 0
                : request.getImageUrls().stream().filter(url -> url != null && !url.isBlank()).count();
        validateNotEmpty(request.getContent(), answers.stream().map(ReviewAnswerRules.Pair::question).toList(), pictureCount);

        // 리뷰 엔티티 생성 및 저장. content 없음은 "", liked·disliked 없음은 false (#229, 칸은 NOT NULL 그대로)
        Review review = Review.builder()
                .marker(marker)
                .user(currentUser)
                .content(contentOrEmpty(request.getContent()))
                .liked(Boolean.TRUE.equals(request.getLiked()))
                .disliked(Boolean.TRUE.equals(request.getDisliked()))
                .build();

        // 답 → ReviewAnswer 생성 후 연동 (cascade로 리뷰와 같은 트랜잭션에 저장)
        for (ReviewAnswerRules.Pair answer : answers) {
            review.addAnswer(ReviewAnswer.builder()
                    .question(answer.question())
                    .answer(answer.answer())
                    .build());
        }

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
                savedReview.getId(),
                FcmService.extraData(
                        "mapId", marker.getMap().getId(),
                        "markerId", marker.getId())
        );

        // pictures는 savedReview.getPictures() 에 이미 들어있음
        return ReviewConverter.toCreateDTO(savedReview, savedCategories, savedReview.getPictures(), savedReview.getAnswers());
    }

    // 리뷰 상세 조회
    public ReviewResponseDTO.Info getReview(Long reviewId) {
        User currentUser = getCurrentUser();
        // 1. 리뷰 및 참여 정보 조회 & 검증
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review review = reviewResult.getReview();

        // 내가 차단한 사람의 리뷰는 없는 것과 같게 답한다 (#204 R2: 알림·딥링크로 들어와도 안 보이게)
        if (review.getUser() != null && userRepository.isBlocking(currentUser.getId(), review.getUser().getId())) {
            log.debug("[ReviewService - getReview] - 차단한 사용자의 리뷰 상세 요청: 리뷰 ID {}, 사용자 ID {}", reviewId, currentUser.getId());
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND);
        }

        // 2. 관련 데이터 조회
        List<ReviewCategory> categories = reviewCategoryRepository.findByReviewId(reviewId);
        List<ReviewPicture> pictures = reviewPictureRepository.findByReviewIdOrderById(reviewId);
        List<ReviewAnswer> answers = reviewAnswerRepository.findByReviewId(reviewId);

        log.debug("[ReviewService - getReview] - 리뷰 조회 완료: 카테고리 {} 개, 사진 {} 개, 답 {} 개",
                categories.size(), pictures.size(), answers.size());

        return ReviewConverter.toInfoDTO(review, categories, pictures, answers, currentUser.getId());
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

        // 내가 차단한 사람의 리뷰를 빼고, totalReviews도 뺀 만큼 줄여 목록 개수와 맞춘다 (#204 R1).
        // 작성자가 탈퇴한 리뷰(user null)는 그대로 둔다. 차단이 없으면 기존과 같다.
        Set<Long> blockedUserIds = new HashSet<>(userRepository.findBlockedUserIdsByBlockerId(currentUser.getId()));
        if (!blockedUserIds.isEmpty()) {
            List<Review> visible = reviews.stream()
                    .filter(review -> review.getUser() == null || !blockedUserIds.contains(review.getUser().getId()))
                    .toList();
            if (totalReviews != null) {
                totalReviews = Math.max(0L, totalReviews - (reviews.size() - visible.size()));
            }
            reviews = visible;
        }
        // 3. 각 리뷰의 카테고리와 사진 조회
        List<ReviewResponseDTO.Info> reviewInfos = convertReviewsToInfoDTOs(reviews, currentUser.getId());

        log.info("[ReviewService - getReviewsByMarker] - 마커별 리뷰 조회 완료: {} 개", reviewInfos.size());
        return ReviewConverter.toMarkerReviewsDTO(markerId, marker.getName(), totalReviews, reviewInfos);
    }

    // 내 리뷰 목록 조회
    public List<ReviewResponseDTO.Info> getMyReviews() {
        User currentUser = getCurrentUser();
        // 1. 내 리뷰 목록 조회
        List<Review> reviews = reviewRepository.findByUserIdOrderByCreatedAtDesc(currentUser.getId());
        // 2. 각 리뷰의 카테고리와 사진 조회
        List<ReviewResponseDTO.Info> reviewInfos = convertReviewsToInfoDTOs(reviews, currentUser.getId());

        log.info("[ReviewService - getMyReviews] - 내 리뷰 조회 완료: {} 개", reviewInfos.size());
        return reviewInfos;
    }

    // 리뷰 수정 (JSON 요청: 새 사진 없음)
    @Transactional
    public ReviewResponseDTO.Info updateReview(Long reviewId, ReviewRequestDTO.Update request) {
        return updateReview(reviewId, request, List.of());
    }

    // 리뷰 수정 (multipart 요청: 새 사진 포함 가능, #135)
    // - request.imageUrls = 수정 뒤에도 남길 "이 리뷰의 기존 사진" 주소 목록. 이 리뷰 사진이 아닌 주소는 무시한다.
    // - newImages = 새로 추가할 사진 파일. 남길 사진 + 새 사진 합계가 MAX_REVIEW_IMAGES를 넘으면 거절한다.
    // - 빠진 사진의 파일만 지운다(남긴 사진의 파일은 지우지 않는다).
    @Transactional
    public ReviewResponseDTO.Info updateReview(Long reviewId, ReviewRequestDTO.Update request,
                                               List<MultipartFile> newImages) {
        // 1) 권한 검증 + 원본 로딩 (파일 저장보다 먼저)
        User currentUser = getCurrentUser();
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review original = reviewResult.getReview();

        // 작성자 검증 (작성자가 탈퇴해 비어 있는 리뷰는 아무도 고칠 수 없다, #212)
        if (!isWrittenBy(original, currentUser)) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND);
        }

        // 2) 남길 사진 / 빠질 사진 계산 (파일명 기준 비교, 기존 순서 유지)
        Set<String> requestedFilenames = new HashSet<>();
        if (request.getImageUrls() != null) {
            for (String url : request.getImageUrls()) {
                if (url != null && !url.isBlank()) {
                    requestedFilenames.add(extractFilenameFromUrl(url));
                }
            }
        }

        List<ReviewPicture> keptPictures = new ArrayList<>();
        List<String> removedFilenames = new ArrayList<>();
        Set<String> existingFilenames = new HashSet<>();
        for (ReviewPicture pic : original.getPictures()) {
            String filename = pic.getPicture() == null ? null : extractFilenameFromUrl(pic.getPicture());
            if (filename != null) {
                existingFilenames.add(filename);
            }
            if (filename != null && requestedFilenames.contains(filename)) {
                keptPictures.add(pic);
            } else if (filename != null) {
                removedFilenames.add(filename);
            }
        }

        requestedFilenames.removeAll(existingFilenames);
        if (!requestedFilenames.isEmpty()) {
            log.warn("[ReviewService - updateReview] - 이 리뷰의 사진이 아닌 주소는 무시: 리뷰 ID {}, 사용자 ID {}, {} 개",
                    reviewId, currentUser.getId(), requestedFilenames.size());
        }

        // 3) 개수 검사 (새 사진이 있을 때만. 구버전 JSON 요청은 기존 사진만 남길 수 있어 검사하지 않는다)
        List<MultipartFile> filesToSave = newImages == null ? List.of()
                : newImages.stream().filter(file -> file != null && !file.isEmpty()).toList();
        if (!filesToSave.isEmpty() && keptPictures.size() + filesToSave.size() > MAX_REVIEW_IMAGES) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_IMAGE_LIMIT_EXCEEDED);
        }

        // 3-1) 선택형 답 검사 (#229). answers 없음·null = 저장된 답 유지(검사 안 함), [] = 모두 삭제, 배열 = 교체.
        // 목록에서 빠진 질문·답도 이 리뷰에 지금 저장된 (질문, 답)과 같으면 허용한다
        java.util.Map<String, ReviewAnswer> storedAnswers = new LinkedHashMap<>();
        for (ReviewAnswer stored : original.getAnswers()) {
            storedAnswers.put(stored.getQuestion(), stored);
        }
        List<ReviewAnswerRules.Pair> requestedAnswers = null;
        if (request.getAnswers() != null) {
            java.util.Map<String, String> storedPairs = new LinkedHashMap<>();
            storedAnswers.forEach((question, stored) -> storedPairs.put(question, stored.getAnswer()));
            requestedAnswers = validateAnswers(request.getAnswers(), storedPairs, reviewId, currentUser.getId());
        }

        // 3-2) 수정 뒤 상태로 글·답·사진이 모두 없으면 거절 (#229, VALIDATION400-2). 새 파일 저장 전에 검사한다
        List<String> questionsAfter = requestedAnswers == null
                ? List.copyOf(storedAnswers.keySet())
                : requestedAnswers.stream().map(ReviewAnswerRules.Pair::question).toList();
        validateNotEmpty(request.getContent(), questionsAfter, keptPictures.size() + filesToSave.size());

        // 4) 새 파일 저장 (하나라도 실패하면 이번에 저장한 파일을 지우고 다시 던진다)
        List<String> savedUrls = saveNewImages(filesToSave);
        boolean txSync = TransactionSynchronizationManager.isSynchronizationActive();
        if (txSync) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_COMMITTED) {
                        // 커밋된 뒤에만 빠진 사진의 파일을 지운다 (롤백 시 파일만 사라지는 일 방지)
                        deleteFiles(removedFilenames);
                    } else if (status == STATUS_ROLLED_BACK) {
                        // 롤백되면 이번에 저장한 새 파일을 지운다 (고아 파일 방지)
                        deleteFiles(urlsToFilenames(savedUrls));
                    }
                }
            });
        }

        // 5) DB 변경
        ReviewResponseDTO.Info response;
        try {
            // 본문/선호 플래그 수정 (변경 감지). 수정은 전체 교체: content 없음은 "", liked·disliked 없음은 false (#229)
            original.update(contentOrEmpty(request.getContent()),
                    Boolean.TRUE.equals(request.getLiked()), Boolean.TRUE.equals(request.getDisliked()));

            // 이미지 재구성: 남길 기존 사진 엔티티는 같은 인스턴스를 다시 붙여 행을 유지하고(orphanRemoval 대상 아님),
            // 빠진 사진만 orphanRemoval로 삭제, 새 사진은 뒤에 추가한다.
            original.clearPictures();
            for (ReviewPicture kept : keptPictures) {
                original.addPicture(kept);
            }
            for (String url : savedUrls) {
                original.addPicture(ReviewPicture.builder()
                        .picture(url)
                        .build());
            }

            // 태그 재구성 (기존 로직 유지)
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

            // 답 재구성 (#229): 질문 기준 비교. 같은 질문은 같은 행의 답만 바꾸고, 빠진 질문은 orphanRemoval로 지우고, 새 질문은 더한다.
            // 같은 질문에 '새 행 INSERT + 옛 행 DELETE'가 생기지 않아 (review_id, question) 유일 제약에 걸리지 않는다
            if (requestedAnswers != null) {
                applyAnswers(original, storedAnswers, requestedAnswers);
            }

            response = ReviewConverter.toInfoDTO(original, newCategories, original.getPictures(),
                    original.getAnswers(), currentUser.getId());
        } catch (RuntimeException e) {
            if (!txSync) {
                // 트랜잭션 동기화가 없으면(단위 테스트 등) 여기서 바로 새 파일을 지운다
                deleteFiles(urlsToFilenames(savedUrls));
            }
            throw e;
        }

        if (!txSync) {
            deleteFiles(removedFilenames);
        }

        log.info("[ReviewService - updateReview] - 리뷰 수정 완료: ID {}, 남긴 사진 {} 개, 새 사진 {} 개, 뺀 사진 {} 개",
                reviewId, keptPictures.size(), savedUrls.size(), removedFilenames.size());
        return response;
    }

    // 리뷰 삭제
    @Transactional
    public void deleteReview(Long reviewId) {
        // 1. 권한 확인
        User currentUser = getCurrentUser();
        ReviewWithParticipationDto reviewResult = getReviewAndValidateParticipation(reviewId, currentUser);
        Review review = reviewResult.getReview();

        // 작성자 검증 (작성자가 탈퇴해 비어 있는 리뷰는 아무도 지울 수 없다, #212)
        if (!isWrittenBy(review, currentUser)) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_NOT_FOUND);
        }

        deleteReviewWithFiles(review);
        log.info("[ReviewService - deleteReview] - 리뷰 삭제 완료: ID {}", reviewId);
    }

    /**
     * 리뷰 삭제 본체(권한 검사 없음). 작성자 삭제(deleteReview)와 관리자 신고 처리(#204 REMOVE)가 같이 쓴다.
     * 태그·사진 행은 orphanRemoval로 함께 지우고, 사진 파일은 DB 커밋 뒤에 지운다(롤백되면 남김).
     * #204 전에는 파일을 DB 삭제 전에 바로 지워, 삭제가 롤백되면 리뷰는 남고 사진 파일만 사라질 수 있었다.
     */
    @Transactional
    public void deleteReviewWithFiles(Review review) {
        List<String> pictureUrls = review.getPictures().stream()
                .map(ReviewPicture::getPicture)
                .toList();

        // 자식 엔티티 (ReviewPictures, ReviewCategories) 정리 (orphanRemoval = true). 답(ReviewAnswer)은 리뷰 삭제 cascade로 함께 지워진다(#229)
        review.clearPictures();
        review.clearCategories();

        // 부모 삭제 (Review)
        reviewRepository.delete(review);

        deletePictureFilesAfterCommit(pictureUrls);
    }

    /**
     * 관리자 신고 처리(#204 REMOVE_PICTURES): 리뷰 글은 두고 사진만 내린다. 반환값은 지운 사진 수.
     * pictureUrls가 null·빈 목록이면 그 리뷰 사진 전부, 아니면 파일명(마지막 '/' 뒤)이 같은 사진만 지운다(리뷰 수정 #135와 같은 비교).
     * 이 리뷰 사진이 아닌 주소는 무시한다. 남긴 사진은 같은 행을 유지하고, 지운 사진 파일은 커밋 뒤 지운다.
     */
    @Transactional
    public int removePicturesByModerator(Review review, List<String> pictureUrls) {
        boolean all = pictureUrls == null || pictureUrls.isEmpty();
        Set<String> targets = new HashSet<>();
        if (!all) {
            for (String url : pictureUrls) {
                if (url != null && !url.isBlank()) {
                    targets.add(extractFilenameFromUrl(url.strip()));
                }
            }
        }

        List<ReviewPicture> kept = new ArrayList<>();
        List<String> removedUrls = new ArrayList<>();
        for (ReviewPicture pic : review.getPictures()) {
            String filename = pic.getPicture() == null ? null : extractFilenameFromUrl(pic.getPicture());
            if (all || (filename != null && targets.contains(filename))) {
                removedUrls.add(pic.getPicture());
            } else {
                kept.add(pic);
            }
        }
        if (removedUrls.isEmpty()) {
            return 0;
        }

        // 남길 사진은 같은 인스턴스를 다시 붙여 행을 유지하고, 빠진 사진만 orphanRemoval로 지운다
        review.clearPictures();
        for (ReviewPicture pic : kept) {
            review.addPicture(pic);
        }
        deletePictureFilesAfterCommit(removedUrls);
        log.info("[ReviewService - removePicturesByModerator] - 리뷰 ID {} 사진 {} 개 내림, {} 개 남김",
                review.getId(), removedUrls.size(), kept.size());
        return removedUrls.size();
    }

    /**
     * 리뷰 사진 파일들을 DB 커밋 뒤에 지운다(롤백되면 남김). 트랜잭션 동기화가 없으면(단위 테스트 등) 바로 지운다.
     * 주소 또는 파일명을 받으며 파일명(마지막 '/' 뒤)으로 리뷰 사진 폴더에서 지운다. 관리자 마커 내리기(#204)도 쓴다.
     */
    public void deletePictureFilesAfterCommit(Collection<String> pictureUrls) {
        List<String> filenames = pictureUrls.stream()
                .filter(url -> url != null && !url.isBlank())
                .map(this::extractFilenameFromUrl)
                .toList();
        if (filenames.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteFiles(filenames);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deleteFiles(filenames);
                }
            }
        });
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
    private List<ReviewResponseDTO.Info> convertReviewsToInfoDTOs(List<Review> reviews, Long viewerId) {
        List<Long> reviewIds = reviews.stream()
                .map(Review::getId)
                .toList();

        List<ReviewCategory> categories =
                reviewCategoryRepository.findByReviewIdIn(reviewIds);

        List<ReviewPicture> pictures =
                reviewPictureRepository.findByReviewIdIn(reviewIds);

        // 선택형 답 (#229): 목록 전체를 한 번에 읽는다
        List<ReviewAnswer> answers = reviewIds.isEmpty() ? List.of()
                : reviewAnswerRepository.findByReviewIdIn(reviewIds);
// 3. reviewId 기준으로 그룹핑 (핵심)
        Map<Long, List<ReviewCategory>> categoryMap =
                categories.stream()
                        .collect(Collectors.groupingBy(c -> c.getReview().getId()));

        Map<Long, List<ReviewPicture>> pictureMap =
                pictures.stream()
                        .collect(Collectors.groupingBy(p -> p.getReview().getId()));

        Map<Long, List<ReviewAnswer>> answerMap =
                answers.stream()
                        .collect(Collectors.groupingBy(a -> a.getReview().getId()));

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
                            reviewPictures,
                            answerMap.getOrDefault(review.getId(), List.of()),
                            viewerId
                    );
                })
                .toList();
        //        return reviews.stream()
//                .map(review -> {
//                    List<ReviewCategory> categories = reviewCategoryRepository.findByReviewId(review.getId());
//                    List<ReviewPicture> pictures = reviewPictureRepository.findByReviewIdOrderById(review.getId());
//                    return ReviewConverter.toInfoDTO(review, categories, pictures, answers, viewerId);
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

    // 새 사진 파일을 하나씩 저장. 중간에 실패하면 이미 저장한 파일을 지우고 예외를 다시 던진다.
    private List<String> saveNewImages(List<MultipartFile> files) {
        List<String> savedUrls = new ArrayList<>();
        try {
            for (MultipartFile file : files) {
                savedUrls.add(fileService.saveImage(file));
            }
        } catch (RuntimeException e) {
            deleteFiles(urlsToFilenames(savedUrls));
            throw e;
        }
        return savedUrls;
    }

    private List<String> urlsToFilenames(List<String> urls) {
        return urls.stream()
                .map(this::extractFilenameFromUrl)
                .toList();
    }

    private void deleteFiles(List<String> filenames) {
        for (String filename : filenames) {
            fileService.deleteFile(filename);
        }
    }

    /**
     * 글·답·사진이 모두 없으면 VALIDATION400-2 (#229). 등록은 요청 기준, 수정은 수정 뒤 상태 기준으로 부른다.
     * 답은 EAT_WAY·SEAT만 있으면 없는 것으로 본다. 공백뿐인 글은 글 없음.
     */
    private void validateNotEmpty(String content, List<String> questionsAfter, long pictureCount) {
        if (!ReviewAnswerRules.hasContent(content) && !ReviewAnswerRules.hasCountedAnswer(questionsAfter) && pictureCount == 0) {
            throw new ReviewExceptionHandler(ErrorStatus.REVIEW_CONTENT_REQUIRED);
        }
    }

    // 답 검사. 거절되면 코드와 리뷰·사용자 id만 WARN으로 남긴다(요청 값은 남기지 않음)
    private List<ReviewAnswerRules.Pair> validateAnswers(List<ReviewRequestDTO.AnswerItem> items, java.util.Map<String, String> stored,
                                                         Long reviewId, Long userId) {
        try {
            return ReviewAnswerRules.validate(items, stored);
        } catch (ReviewExceptionHandler e) {
            log.warn("[ReviewService - validateAnswers] - 리뷰 답 거절: 코드 {}, 리뷰 ID {}, 사용자 ID {}, 답 {} 개",
                    e.getErrorReasonHttpStatus().getCode(), reviewId, userId, items == null ? 0 : items.size());
            throw e;
        }
    }

    private static String contentOrEmpty(String content) {
        return content == null ? "" : content;
    }

    // 질문 기준 비교로 답 행을 고친다(수정 R1, #229)
    private void applyAnswers(Review review, java.util.Map<String, ReviewAnswer> stored, List<ReviewAnswerRules.Pair> requested) {
        Set<String> requestedQuestions = requested.stream().map(ReviewAnswerRules.Pair::question).collect(Collectors.toSet());
        for (ReviewAnswer old : stored.values()) {
            if (!requestedQuestions.contains(old.getQuestion())) {
                review.removeAnswer(old);
            }
        }
        for (ReviewAnswerRules.Pair pair : requested) {
            ReviewAnswer existing = stored.get(pair.question());
            if (existing != null) {
                existing.changeAnswer(pair.answer());
            } else {
                review.addAnswer(ReviewAnswer.builder()
                        .question(pair.question())
                        .answer(pair.answer())
                        .build());
            }
        }
    }

    // 작성자 비교. 작성자가 탈퇴한 리뷰(user null)는 누구의 것도 아니다(#212, 전에는 NPE로 500)
    private boolean isWrittenBy(Review review, User user) {
        return review.getUser() != null && review.getUser().getId().equals(user.getId());
    }
}
