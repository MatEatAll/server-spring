package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.service.FileService;
import com.eatall.backend.service.ReviewService;
import com.eatall.backend.web.dto.reviewdto.ReviewRequestDTO;
import com.eatall.backend.web.dto.reviewdto.ReviewResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/reviews")
@Tag(name = "Review", description = "리뷰 관련 API (이미지 포함)")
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
        MediaType mediaType = getMediaTypeForImage(filename);

        log.debug("[ReviewController - getReviewImage] - 이미지 조회 성공: {}", filename);

        return ResponseEntity.ok()
                .contentType(mediaType)
                .header(HttpHeaders.CACHE_CONTROL, "max-age=31536000") // 1년 캐시
                .body(resource);
    }

    @Operation(summary = "단일 리뷰 이미지 업로드", description = "리뷰용 이미지 파일을 단일 업로드합니다. (테스트용)")
    @PostMapping(value = "/images/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<Map<String, Object>> uploadReviewImage(
            @Parameter(description = "업로드할 이미지 파일")
            @RequestParam("file") MultipartFile file) {

        log.info("[ReviewController - uploadReviewImage] - 리뷰 이미지 업로드 요청: {}", file.getOriginalFilename());

        String imageUrl = fileService.saveImage(file);

        Map<String, Object> response = new HashMap<>();
        response.put("imageUrl", imageUrl);
        response.put("originalName", file.getOriginalFilename());
        response.put("size", file.getSize());

        log.info("[ReviewController - uploadReviewImage] - 리뷰 이미지 업로드 성공: {}", imageUrl);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "다중 리뷰 이미지 업로드", description = "리뷰용 이미지 파일을 다중 업로드합니다. (테스트용)")
    @PostMapping("/images/upload/multiple")
    public ApiResponse<Map<String, Object>> uploadReviewImages(
            @Parameter(description = "업로드할 이미지 파일들")
            @RequestParam("files") List<MultipartFile> files) {

        log.info("[ReviewController - uploadReviewImages] - 다중 리뷰 이미지 업로드 요청: {} 개", files.size());

        List<String> imageUrls = fileService.saveImages(files);

        Map<String, Object> response = new HashMap<>();
        response.put("imageUrls", imageUrls);
        response.put("count", imageUrls.size());
        response.put("uploadedFiles", files.stream()
                .filter(file -> !file.isEmpty())
                .map(MultipartFile::getOriginalFilename)
                .toList());

        log.info("[ReviewController - uploadReviewImages] - 다중 리뷰 이미지 업로드 성공: {} 개", imageUrls.size());
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 이미지 삭제", description = "업로드된 리뷰 이미지를 삭제합니다. (테스트용)")
    @DeleteMapping("/images/{filename}")
    public ApiResponse<Map<String, Object>> deleteReviewImage(
            @Parameter(description = "삭제할 이미지 파일명", example = "uuid-filename.jpg")
            @PathVariable String filename) {

        log.info("[ReviewController - deleteReviewImage] - 리뷰 이미지 삭제 요청: {}", filename);

        String fileUrl = "/api/reviews/images/" + filename;
        boolean deleted = fileService.deleteFile(fileUrl);

        Map<String, Object> response = new HashMap<>();
        response.put("deleted", deleted);
        response.put("filename", filename);
        response.put("message", deleted ? "이미지가 성공적으로 삭제되었습니다." : "이미지를 찾을 수 없거나 삭제에 실패했습니다.");

        if (deleted) {
            log.info("[ReviewController - deleteReviewImage] - 이미지 삭제 성공: {}", filename);
        } else {
            log.warn("[ReviewController - deleteReviewImage] - 이미지 삭제 실패: {}", filename);
        }

        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 이미지 존재 확인", description = "업로드된 리뷰 이미지의 존재 여부를 확인합니다. (테스트용)")
    @GetMapping("/images/{filename}/exists")
    public ApiResponse<Map<String, Object>> checkReviewImageExists(
            @Parameter(description = "확인할 이미지 파일명", example = "uuid-filename.jpg")
            @PathVariable String filename) {

        log.debug("[ReviewController - checkReviewImageExists] - 리뷰 이미지 존재 확인 요청: {}", filename);

        String fileUrl = "/api/reviews/images/" + filename;
        boolean exists = fileService.fileExists(fileUrl);

        Map<String, Object> response = new HashMap<>();
        response.put("filename", filename);
        response.put("exists", exists);
        response.put("message", exists ? "이미지가 존재합니다." : "이미지가 존재하지 않습니다.");

        log.debug("[ReviewController - checkReviewImageExists] - 이미지 존재 확인: {} -> {}", filename, exists);
        return ApiResponse.onSuccess(response);
    }

    // 이미지 관련 유틸리티 메서드 //

    /**
     * 파일 확장자에 따른 MediaType 반환
     */
    private MediaType getMediaTypeForImage(String filename) {
        String extension = filename.substring(filename.lastIndexOf(".") + 1).toLowerCase();

        return switch (extension) {
            case "jpg", "jpeg" -> MediaType.IMAGE_JPEG;
            case "png" -> MediaType.IMAGE_PNG;
            case "gif" -> MediaType.IMAGE_GIF;
            case "webp" -> MediaType.parseMediaType("image/webp");
            default -> MediaType.APPLICATION_OCTET_STREAM;
        };
    }

    // 리뷰 관련 엔드포인트 //
    @Operation(summary = "리뷰 생성", description = "특정 마커에 대한 새로운 리뷰를 생성합니다.")
    @PostMapping
    public ApiResponse<ReviewResponseDTO.Create> createReview(
            @Valid @RequestBody ReviewRequestDTO.Create request) {

        log.info("[ReviewController - createReview] - 리뷰 생성 요청: 마커 ID {}", request.getMarkerId());

        ReviewResponseDTO.Create response = reviewService.createReview(request);

        log.info("[ReviewController - createReview] - 리뷰 생성 성공: 리뷰 ID {}", response.getReviewId());
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "리뷰 상세 조회", description = "특정 리뷰의 상세 정보를 조회합니다.")
    @GetMapping("/{reviewId}")
    public ApiResponse<ReviewResponseDTO.Info> getReview(
            @Parameter(description = "리뷰 ID", example = "1")
            @PathVariable Long reviewId) {

        log.info("[ReviewController - getReview] - 리뷰 상세 조회: 리뷰 ID {}", reviewId);

        ReviewResponseDTO.Info response = reviewService.getReview(reviewId);
        return ApiResponse.onSuccess(response);
    }

    @Operation(summary = "마커별 리뷰 목록 조회", description = "특정 마커의 모든 리뷰를 조회합니다.")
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

    @Operation(summary = "리뷰 수정", description = "내가 작성한 리뷰를 수정합니다.")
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
}