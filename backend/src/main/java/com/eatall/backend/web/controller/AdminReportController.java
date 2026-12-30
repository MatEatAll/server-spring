package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.service.AdminReportService;
import com.eatall.backend.web.dto.reportdto.ReportRequestDTO;
import com.eatall.backend.web.dto.reportdto.ReportResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * 관리자 신고 목록·처리 (#204). /api/admin/** 는 Security에서 로그인만 확인하므로
 * 관리자 확인은 AdminReportService가 한다(아니면 REPORT403-1). 새 메서드도 서비스에서 validateAdmin()을 먼저 부른다.
 */
@Tag(name = "Admin", description = "관리자 로그인, 채팅 등 관리자 관련 API")
@RestController
@RequestMapping("/api/admin/reports")
@RequiredArgsConstructor
public class AdminReportController {

    private final AdminReportService adminReportService;

    @Operation(summary = "신고 목록 (관리자)", description = """
            관리자 토큰(POST /admin/login)으로 신고 목록을 봅니다. 신고 시각 최신순(같으면 신고 번호 내림차순).

            - `status`: 생략 = `PENDING`(처리 대기), `ALL` = 전체, `RESOLVED`·`DISMISSED`. 대소문자 무관.
            - `targetType`: 생략 = 전체, `REVIEW`·`MARKER`·`MAP`·`USER`.
            - `page`: 0부터(음수는 0), `size`: 기본 20, 1~100으로 자름.
            - 항목: 신고 정보, 신고자(탈퇴했으면 `reporterId` null·`reporterNickname` "존재하지 않는 회원입니다"),
              `targetUserId`(대상 작성자·소유자·본인), `targetSnapshot`(신고 당시 내용), `targetExists`(지금도 있는지),
              `pendingReportCountForTarget`(같은 대상의 대기 신고 수), 처리 기록(`action`, `adminMemo`, `processedBy`, `processedAt`).

            관리자가 아니면 `REPORT403-1`, 없는 `status`·`targetType` 값은 `REPORT400-1`. 실패는 HTTP 200 + isSuccess:false.
            """)
    @GetMapping
    public ApiResponse<ReportResponseDTO.AdminReportList> getReports(
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "targetType", required = false) String targetType,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "size", required = false) Integer size) {
        return ApiResponse.onSuccess(adminReportService.getReports(status, targetType, page, size));
    }

    @Operation(summary = "신고 처리 (관리자)", description = """
            신고된 글·사진을 내리거나 기각합니다. **같은 대상의 처리 대기 신고를 모두** 같은 결과로 닫습니다(`closedReportCount`).

            | 대상 | `REMOVE` | `REMOVE_PICTURES` |
            |---|---|---|
            | 리뷰 | 리뷰 삭제(태그·사진 포함, **되돌릴 수 없음**) | 사진만 삭제(`pictureUrls`로 지정, 없으면 전부), 글은 유지 |
            | 마커 | 마커 **완전 삭제**(지운 마커여도). 그 마커의 **다른 멤버 리뷰·사진까지 모두 삭제**, 복구 목록에도 안 나옴 | 쓸 수 없음 `REPORT400-5` |
            | 지도 | 지도는 지우지 않고 가림: 제목 "운영 정책에 따라 가려진 지도", 설명 빈 값, 대표 사진 삭제. 멤버·마커·리뷰는 그대로 | 대표 사진만 삭제 |
            | 사용자 | 쓸 수 없음 `REPORT400-5`(닉네임 변경·계정 정지 기능 없음) | 프로필 사진을 기본 그림(CAT)으로. 닉네임은 그대로 |

            - `DISMISS`: 문제없음. 대상은 그대로 두고 신고를 `DISMISSED`로 닫습니다.
            - 대상이 이미 없으면(작성자가 지움 등) 내리기 없이 닫고 `targetFound: false`.
            - 사진 파일은 처리가 저장된 뒤 지웁니다. 신고 당시 내용은 목록의 `targetSnapshot`으로 계속 볼 수 있습니다(사진 파일은 지워져 열리지 않음).
            - 처리된 신고를 신고자가 다시 하면 같은 신고가 다시 `PENDING`이 됩니다.
            - `memo`: 선택, 최대 500자.

            **오류** (HTTP 200 + isSuccess:false): 관리자 아님 `REPORT403-1`(신고 존재 여부와 무관하게 먼저), `action` 누락 `VALIDATION400-1`,
            없는 조치 `REPORT400-1`, 없는 신고 `REPORT404-2`, 이미 처리된 신고 `REPORT400-4`, 이 대상에 쓸 수 없는 조치 `REPORT400-5`,
            `memo` 500자·`pictureUrls` 20개 초과 `VALIDATION400-4`.
            검사 순서: 요청 본문 형식 검사(`VALIDATION400-1`·`VALIDATION400-4`)가 가장 먼저이고, 그다음 관리자 확인(`REPORT403-1`), 그 뒤 나머지입니다.
            따라서 관리자가 아닌 사용자가 `action` 없이 보내면 `VALIDATION400-1`을 받습니다(신고 존재 여부는 드러나지 않음).
            """)
    @PostMapping("/{reportId}/resolve")
    public ApiResponse<ReportResponseDTO.Resolve> resolve(@PathVariable("reportId") Long reportId,
                                                          @Valid @RequestBody ReportRequestDTO.Resolve request) {
        return ApiResponse.onSuccess(adminReportService.resolve(reportId, request));
    }
}
