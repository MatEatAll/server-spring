package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.NoticeService;
import com.eatall.backend.web.dto.noticedto.NoticeRequestDTO;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 관리자 웹 공지 쓰기 (#199). /api/admin/** 는 Security에서 로그인만 확인하므로
 * 관리자 확인은 NoticeService가 한다(아니면 NOTICE403-1).
 */
@Tag(name = "Admin", description = "관리자 로그인, 채팅 등 관리자 관련 API")
@RestController
@RequestMapping("/api/admin/notices")
@RequiredArgsConstructor
public class AdminNoticeController {
    private final NoticeService noticeService;

    @Operation(
            summary = "공지사항 작성 (관리자)",
            description = "관리자 토큰(POST /admin/login)으로 공지를 올립니다. 제목 1~100자(앞뒤 공백 제거), 본문 1~5000자(줄바꿈 그대로). "
                    + "관리자가 아니면 NOTICE403-1(HTTP 200 + isSuccess:false)."
    )
    @PostMapping
    public ApiResponse<NoticeResponseDTO.Detail> createNotice(@Valid @RequestBody NoticeRequestDTO.Upsert request) {
        return ApiResponse.onSuccess(noticeService.createNotice(request));
    }

    @Operation(
            summary = "공지사항 수정 (관리자)",
            description = "제목·본문 전체를 바꿉니다. 올린 시각(createdAt)은 그대로라 목록 순서는 바뀌지 않습니다. "
                    + "관리자가 아니면 NOTICE403-1, 없거나 지운 공지면 NOTICE404-1."
    )
    @PutMapping("/{noticeId}")
    public ApiResponse<NoticeResponseDTO.Detail> updateNotice(@PathVariable Long noticeId,
                                                              @Valid @RequestBody NoticeRequestDTO.Upsert request) {
        return ApiResponse.onSuccess(noticeService.updateNotice(noticeId, request));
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
