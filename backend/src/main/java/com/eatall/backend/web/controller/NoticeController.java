package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.NoticeService;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Notice", description = "공지사항 조회 API (앱·관리자 웹 공용, 로그인 필요)")
@RestController
@RequestMapping("/api/notices")
@RequiredArgsConstructor
public class NoticeController {
    private final NoticeService noticeService;

    @Operation(
            summary = "공지사항 목록 조회",
            description = "지우지 않은 공지를 올린 시각 최신순(createdAt DESC, id DESC, 고정)으로 나눠서 줍니다. "
                    + "목록에는 본문이 없습니다(본문은 상세 조회). 글이 없으면 notices는 빈 배열입니다. "
                    + "noticeId는 DB 번호라 중간에 빠진 번호가 있을 수 있습니다. "
                    + "#214: 항목마다 type(UPDATE/NOTICE, 이 기능 전 공지는 NOTICE), changeCount(변화 개수, NOTICE는 0), appVersion(없으면 null)이 있습니다."
    )
    @GetMapping
    public ApiResponse<NoticeResponseDTO.NoticeList> getNotices(
            @Parameter(description = "쪽 번호, 0부터 (음수면 0)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "한 쪽 크기, 기본 20 (1~50으로 자름)") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.onSuccess(noticeService.getNotices(page, size));
    }

    @Operation(
            summary = "공지사항 상세 조회",
            description = "제목, 본문(줄바꿈 \\n 그대로), 올린 시각, 수정 시각을 줍니다. "
                    + "#214: type(UPDATE/NOTICE), appVersion(없으면 null), changes(관리자가 정한 순서, NOTICE는 빈 배열)도 줍니다. "
                    + "changes[]는 kind(NEW/BETTER/FIXED), text, note·imageUrl·imageDarkUrl(없으면 null). "
                    + "그림 주소는 리뷰·지도 사진처럼 로그인 토큰을 붙여 받습니다. UPDATE의 content는 비어 있으면 빈 문자열(\"\")입니다. "
                    + "없거나 지운 공지면 NOTICE404-1(HTTP 200 + isSuccess:false)."
    )
    @GetMapping("/{noticeId}")
    public ApiResponse<NoticeResponseDTO.Detail> getNotice(@PathVariable Long noticeId) {
        return ApiResponse.onSuccess(noticeService.getNotice(noticeId));
    }
}
