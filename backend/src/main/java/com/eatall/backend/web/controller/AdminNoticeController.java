package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.NoticeService;
import com.eatall.backend.web.dto.noticedto.NoticeRequestDTO;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * 관리자 웹 공지 쓰기 (#199, #214). /api/admin/** 는 Security에서 로그인만 확인하므로
 * 관리자 확인은 NoticeService가 한다(아니면 NOTICE403-1). 새 메서드도 서비스에서 validateAdmin()을 먼저 부른다.
 */
@Tag(name = "Admin", description = "관리자 로그인, 채팅 등 관리자 관련 API")
@RestController
@RequestMapping("/api/admin/notices")
@RequiredArgsConstructor
public class AdminNoticeController {
    private final NoticeService noticeService;

    @Operation(
            summary = "공지사항 작성 (관리자)",
            description = "관리자 토큰(POST /admin/login)으로 공지를 올립니다. JSON 한 번에 보냅니다(그림은 POST /api/admin/notices/images로 먼저 올리고 받은 주소를 넣음).\n\n"
                    + "- type 생략·NOTICE(일반 공지): 제목 1~100자(앞뒤 공백 제거), 본문 1~5000자(줄바꿈 그대로) 필수(비면 VALIDATION400-2), changes는 생략·빈 배열(있으면 NOTICE400-3).\n"
                    + "- type UPDATE(업데이트 소식): changes 1~20개 필수(없으면 NOTICE400-2), 보낸 순서대로 저장. content는 생략 가능(빈 문자열로 저장). "
                    + "title을 비우면 첫 변화 text로 채움.\n"
                    + "- changes[]: kind NEW/BETTER/FIXED(없음 VALIDATION400-1, 그 밖 VALIDATION400-5), text 1~40자, note 0~40자(선택), "
                    + "imageUrl·imageDarkUrl(각각 선택, 이 서버가 올린 공지 그림 주소만, 아니면 NOTICE400-1).\n"
                    + "- appVersion: 선택, 최대 20자.\n\n"
                    + "관리자가 아니면 NOTICE403-1. 실패는 모두 HTTP 200 + isSuccess:false."
    )
    @PostMapping
    public ApiResponse<NoticeResponseDTO.Detail> createNotice(@Valid @RequestBody NoticeRequestDTO.Upsert request) {
        return ApiResponse.onSuccess(noticeService.createNotice(request));
    }

    @Operation(
            summary = "공지사항 수정 (관리자)",
            description = "모든 값(type·제목·본문·appVersion·changes)을 전체 교체합니다. 요청 규칙은 작성과 같습니다. "
                    + "그림을 그대로 두려면 받았던 주소를 다시 넣고, 새 목록에서 빠진 그림 파일은 저장 뒤 지워집니다(다른 공지가 쓰는 그림은 남김). "
                    + "올린 시각(createdAt)은 그대로라 목록 순서는 바뀌지 않습니다. "
                    + "관리자가 아니면 NOTICE403-1, 없거나 지운 공지면 NOTICE404-1."
    )
    @PutMapping("/{noticeId}")
    public ApiResponse<NoticeResponseDTO.Detail> updateNotice(@PathVariable Long noticeId,
                                                              @Valid @RequestBody NoticeRequestDTO.Upsert request) {
        return ApiResponse.onSuccess(noticeService.updateNotice(noticeId, request));
    }

    @Operation(
            summary = "공지 그림 올리기 (관리자)",
            description = "공지 변화(changes[])에 넣을 그림 한 장을 올리고 주소(imageUrl)를 받습니다 (#214). multipart 파트 이름은 image. "
                    + "밝은 그림·어두운 그림은 각각 한 번씩 올립니다. 받은 주소를 공지 작성·수정의 changes[].imageUrl 또는 imageDarkUrl에 넣습니다.\n\n"
                    + "주소는 리뷰·지도 사진과 같은 GET /api/reviews/images/{filename}이고 로그인 토큰을 붙여 엽니다(없으면 401 COMMON401). "
                    + "관리자가 아니면 NOTICE403-1(파일 저장 안 함). 파일 검사는 리뷰 사진과 같음: 파트 없음·빈 파일 FILE400-3, 10MB 초과 FILE400-4, "
                    + "jpg·jpeg·png·gif·webp 아님 FILE400-5, 확장자 없음 FILE400-6, 요청 전체 한도 초과 HTTP 413 FILE400-9. "
                    + "올리고 공지에 쓰지 않은 그림은 서버에 남습니다."
    )
    @PostMapping(value = "/images", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<NoticeResponseDTO.Image> uploadImage(
            @RequestPart(value = "image", required = false) MultipartFile image) {
        return ApiResponse.onSuccess(noticeService.uploadImage(image));
    }

    @Operation(
            summary = "공지사항 삭제 (관리자)",
            description = "공지를 지웁니다(앱 목록·상세에서 사라짐). 관리자가 아니면 NOTICE403-1, 없거나 이미 지운 공지면 NOTICE404-1."
    )
    @DeleteMapping("/{noticeId}")
    public ApiResponse<NoticeResponseDTO.Deleted> deleteNotice(@PathVariable Long noticeId) {
        return ApiResponse.onSuccess(noticeService.deleteNotice(noticeId));
    }
}
