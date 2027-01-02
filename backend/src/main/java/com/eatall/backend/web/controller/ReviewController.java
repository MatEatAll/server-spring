package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.service.FileService;
import com.eatall.backend.service.ReviewService;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/reviews")
@Tag(name = "Review", description = "리뷰 관련 API (이미지 업로드 포함)")
public class ReviewController {

    private final FileService fileService;
    private final ReviewService reviewService;

    // 이미지 관련 엔드포인트 //
    @Operation(summary = "리뷰 이미지 조회", description = "업로드된 리뷰 이미지 파일을 조회합니다.")
    @GetMapping("/images/{filename}")
    public ResponseEntity<Resource> getReviewImage(
            @Parameter(description = "이미지 파일명", example = "uuid-filename.jpg")
            @PathVariable String filename) {

        log.debug("[ReviewController - getReviewImage] - 리뷰 이미지 조회 요청: {}", filename);

        Resource resource = fileService.getImageResource(filename);

        log.debug("[ReviewController - getReviewImage] - 이미지 조회 성공: {}", filename);

        return ResponseEntity.ok()
                .contentType(fileService.getMediaType(filename))
                .header(HttpHeaders.CACHE_CONTROL, "max-age=31536000") // 1년 캐시
                .body(resource);
    }

    @Getter
    @Setter
    @Schema(description = "리뷰 등록 review 파트(JSON). 모르는 키가 있으면 HTTP 400")
    public static class CreateReviewWithFiles {
        private Long markerId;
        @Schema(description = "리뷰 내용. 답(EAT_WAY·SEAT 제외)이나 사진이 있으면 없어도 된다(없으면 \"\" 저장). "
                + "글·답·사진이 모두 없으면 VALIDATION400-2 (#229)")
        private String content;
        @Schema(description = "좋아요 여부. 없으면 false")
        private Boolean liked;
        @Schema(description = "싫어요 여부. 없으면 false")
        private Boolean disliked;
        private List<String> tags;  // String으로 받아서 ReviewTag로 변환
        @Schema(description = "선택형 평가 답 (#229). 답하지 않은 질문은 보내지 않는다. 한 리뷰에 같은 질문은 하나. "
                + "모르는 질문 REVIEW400-3, 질문에 맞지 않는 답 REVIEW400-4, 같은 질문 두 번 REVIEW400-5(리뷰 전체를 저장하지 않음)")
        private List<ReviewRequestDTO.AnswerItem> answers;
    }

    @Operation(summary = "리뷰 생성 (이미지 업로드 포함)", description = "특정 마커에 대한 새로운 리뷰를 이미지와 함께 생성합니다. "
            + "업로드 한도: 사진 한 장 최대 10MB, 요청 전체(review 파트 + 사진 합계) 최대 110MB. "
            + "넘으면 HTTP 413 + FILE400-9(JSON). "
            + "마커가 있는 지도의 권한이 EDIT·ALL인 멤버만 작성할 수 있고, READ 멤버는 MAP400-2를 받습니다. "
            + "선택형 평가 답 answers를 함께 저장합니다(#229). 답(EAT_WAY·SEAT만 있는 경우 제외)이나 사진이 있으면 content 없이 저장되고, "
            + "글·답·사진이 모두 없으면 VALIDATION400-2입니다.")
    @PostMapping
    public ApiResponse<ReviewResponseDTO.Create> createReviewWithFiles(
            @Parameter(description = "리뷰 데이터 (JSON)")
            @RequestPart("review") @Valid CreateReviewWithFiles reviewData,
            @Parameter(description = "업로드할 이미지 파일들")
            @RequestPart(value = "images", required = false) List<MultipartFile> images) {

        log.info("[ReviewController - createReviewWithFiles] - 이미지 포함 리뷰 생성 요청: 마커 ID {}, 이미지 {} 개",
                reviewData.getMarkerId(), images != null ? images.size() : 0);

        // 1. 파일 업로드
        List<String> imageUrls = List.of();
        if (images != null && !images.isEmpty()) {
            imageUrls = fileService.saveImages(images);
            log.info("[ReviewController - createReviewWithFiles] - 이미지 업로드 성공: {} 개", imageUrls.size());
        }

        // 2. 기존 DTO로 변환
        ReviewRequestDTO.Create request = ReviewRequestDTO.Create.builder()
                .markerId(reviewData.getMarkerId())
                .content(reviewData.getContent())
                .liked(reviewData.getLiked())
                .disliked(reviewData.getDisliked())
                .tags(convertStringToTags(reviewData.getTags()))
                .imageUrls(imageUrls)
                .answers(reviewData.getAnswers())
                .build();

        ReviewResponseDTO.Create response = reviewService.createReview(request);

        log.info("[ReviewController - createReviewWithFiles] - 이미지 포함 리뷰 생성 성공: 리뷰 ID {}", response.getReviewId());
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 상세 조회", description = "특정 리뷰의 상세 정보를 조회합니다. "
            + "내가 차단한 사람이 쓴 리뷰는 없는 리뷰와 같게 REVIEW400-1입니다 (#204).")
    @GetMapping("/{reviewId}")
    public ApiResponse<ReviewResponseDTO.Info> getReview(
            @Parameter(description = "리뷰 ID", example = "1")
            @PathVariable Long reviewId) {

        log.info("[ReviewController - getReview] - 리뷰 상세 조회: 리뷰 ID {}", reviewId);

        ReviewResponseDTO.Info response = reviewService.getReview(reviewId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커별 리뷰 목록 조회", description = "특정 마커의 모든 리뷰를 조회합니다. "
            + "내가 차단한 사람이 쓴 리뷰는 reviews와 totalReviews에서 빠집니다(작성자가 탈퇴한 리뷰는 그대로). "
            + "마커 응답의 reviewCount는 차단과 관계없이 전체 수라 이 목록 개수와 다를 수 있습니다 (#204).")
    @GetMapping("/marker/{markerId}")
    public ApiResponse<ReviewResponseDTO.MarkerReviews> getReviewsByMarker(
            @Parameter(description = "마커 ID", example = "1")
            @PathVariable Long markerId) {

        log.info("[ReviewController - getReviewsByMarker] - 마커별 리뷰 조회: 마커 ID {}", markerId);

        ReviewResponseDTO.MarkerReviews response = reviewService.getReviewsByMarker(markerId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "내 리뷰 목록 조회", description = "현재 로그인한 사용자가 작성한 모든 리뷰를 조회합니다.")
    @GetMapping("/my")
    public ApiResponse<List<ReviewResponseDTO.Info>> getMyReviews() {

        log.info("[ReviewController - getMyReviews] - 내 리뷰 목록 조회");

        List<ReviewResponseDTO.Info> response = reviewService.getMyReviews();
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 수정", description = "내가 작성한 리뷰를 수정합니다. 전체 교체 방식입니다(liked·disliked 없음은 false, content 없음은 \"\"). "
            + "answers(#229): 없음·null이면 저장된 답 그대로, []이면 모두 삭제, 배열이면 그 내용으로 교체. "
            + "수정 뒤 글·답(EAT_WAY·SEAT만 있는 경우 제외)·사진이 모두 없으면 VALIDATION400-2입니다.")
    @PutMapping("/{reviewId}")
    public ApiResponse<ReviewResponseDTO.Info> updateReview(
            @Parameter(description = "리뷰 ID", example = "1")
            @PathVariable Long reviewId,
            @Valid @RequestBody ReviewRequestDTO.Update request) {

        log.info("[ReviewController - updateReview] - 리뷰 수정 요청: 리뷰 ID {}", reviewId);

        ReviewResponseDTO.Info response = reviewService.updateReview(reviewId, request);

        log.info("[ReviewController - updateReview] - 리뷰 수정 성공: 리뷰 ID {}", reviewId);
        return ApiResponse.onSuccess(response);
    }

    // 같은 주소로 multipart/form-data 요청이 오면 이 메서드가 처리한다 (#135).
    // JSON 요청은 consumes 조건에 맞지 않아 위의 기존 updateReview로 간다.
    @Operation(summary = "리뷰 수정 (새 이미지 추가 포함)",
            description = "multipart/form-data로 보내면 리뷰를 수정하면서 새 사진을 추가합니다. "
                    + "'review' 파트(Content-Type: application/json)는 JSON 수정 요청과 같은 형식이며, "
                    + "imageUrls에는 수정 뒤에도 남길 기존 사진 주소를 넣습니다(이 리뷰의 사진이 아닌 주소는 무시). "
                    + "'images' 파트는 새 사진 파일 0~n개입니다. 남길 사진 + 새 사진은 최대 10장이며, "
                    + "넘으면 REVIEW400-2. 파일 형식·크기 오류는 FILE400-4/5/6. "
                    + "업로드 한도: 사진 한 장 최대 10MB, 요청 전체 최대 110MB. 넘으면 HTTP 413 + FILE400-9(JSON). "
                    + "answers·content 규칙은 JSON 수정과 같습니다(#229).")
    @PutMapping(value = "/{reviewId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<ReviewResponseDTO.Info> updateReviewWithFiles(
            @Parameter(description = "리뷰 ID", example = "1")
            @PathVariable Long reviewId,
            @Parameter(description = "리뷰 수정 데이터 (JSON)")
            @RequestPart("review") @Valid ReviewRequestDTO.Update request,
            @Parameter(description = "새로 추가할 이미지 파일들")
            @RequestPart(value = "images", required = false) List<MultipartFile> images) {

        log.info("[ReviewController - updateReviewWithFiles] - 이미지 포함 리뷰 수정 요청: 리뷰 ID {}, 새 이미지 {} 개",
                reviewId, images != null ? images.size() : 0);

        ReviewResponseDTO.Info response = reviewService.updateReview(reviewId, request,
                images != null ? images : List.of());

        log.info("[ReviewController - updateReviewWithFiles] - 이미지 포함 리뷰 수정 성공: 리뷰 ID {}", reviewId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 삭제", description = "내가 작성한 리뷰를 삭제합니다.")
    @DeleteMapping("/{reviewId}")
    public ApiResponse<SuccessStatus> deleteReview(
            @Parameter(description = "리뷰 ID", example = "1")
            @PathVariable Long reviewId) {

        log.info("[ReviewController - deleteReview] - 리뷰 삭제 요청: 리뷰 ID {}", reviewId);

        reviewService.deleteReview(reviewId);

        log.info("[ReviewController - deleteReview] - 리뷰 삭제 성공: 리뷰 ID {}", reviewId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    // 유틸리티 메서드 //

    /**
     * String 태그를 ReviewTag enum으로 변환
     */
    private List<ReviewTag> convertStringToTags(List<String> tagStrings) {
        if (tagStrings == null || tagStrings.isEmpty()) {
            return List.of();
        }

        return tagStrings.stream()
                .map(tagString -> {
                    try {
                        // 번호("1")와 이름("UNCOMFORTABLE_SPACE")을 모두 받는다 (#155)
                        return ReviewTag.fromText(tagString);
                    } catch (IllegalArgumentException e) {
                        log.warn("[ReviewController - convertStringToTags] - 유효하지 않은 태그: {}", tagString);
                        return null;
                    }
                })
                .filter(tag -> tag != null)
                .toList();
    }
}
