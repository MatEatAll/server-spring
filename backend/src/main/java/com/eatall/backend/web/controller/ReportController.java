package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.service.ReportService;
import com.eatall.backend.web.dto.reportdto.ReportRequestDTO;
import com.eatall.backend.web.dto.reportdto.ReportResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 신고하기 (#204). /api/** 아래라 로그인이 필요하다(토큰 없으면 401 COMMON401, SecurityConfig 변경 없음).
 */
@Slf4j
@Tag(name = "Report", description = "신고 API")
@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final ReportService reportService;

    @Operation(summary = "신고하기", description = """
            리뷰·마커·지도·사용자를 신고합니다. 운영자가 확인해 글·사진을 내리거나 기각합니다. 신고당한 사람에게는 알리지 않습니다.

            **요청**: `targetType`(`REVIEW`·`MARKER`·`MAP`·`USER`), `targetId`(그 대상의 id), `reason`, `detail`(선택, 최대 500자). 종류·이유는 대소문자 무관.

            **이유 `reason`** (네 종류 모두 같은 목록, 앱 고정 목록 — 목록 API 없음)
            `SPAM` 광고·도배, `ABUSE` 욕설·비방·혐오, `SEXUAL` 음란·선정적인 내용, `VIOLENCE` 폭력·위협,
            `ILLEGAL` 불법 정보·위험한 행동, `PRIVACY` 개인정보 노출, `FALSE_INFO` 거짓 정보, `OTHER` 기타

            **누가 무엇을 신고할 수 있나**
            - 리뷰·마커: 내가 지금 참여 중인 지도의 것만(아니면 없음과 같게 `REPORT404-1`). 지운 마커는 `REPORT404-1`.
            - 지도: 누구나(참여 여부 무관). 내가 소유자인 지도는 `REPORT400-2`.
            - 사용자: 누구나. 나 자신은 `REPORT400-2`. (차단도 함께 하려면 `POST /api/user/blocks/{userId}`를 따로 부릅니다.)
            - 내가 쓴 리뷰·내가 만든 마커도 `REPORT400-2`.

            **응답**: `reportId`, `alreadyReported`, `reportedAt`.
            - 같은 대상을 이미 신고해 **처리 대기 중**이면 오류가 아니라 성공으로, 같은 `reportId`와 `alreadyReported: true`, 처음 신고 시각을 줍니다
              (이번 이유·덧붙임은 저장하지 않음). 여러 번 눌러도 안전합니다.
            - 운영자가 처리(내리기·기각)한 뒤 같은 대상을 다시 신고하면 같은 `reportId`로 다시 접수되고 `alreadyReported: false`입니다.

            **오류** (실패도 HTTP 200 + `isSuccess:false`, 토큰 없음만 401)
            - `targetType`·`targetId`·`reason` 누락 `VALIDATION400-1`, `detail` 500자 초과 `VALIDATION400-4`
            - 없는 종류·이유 `REPORT400-1` "신고 종류나 이유가 올바르지 않습니다."
            - 대상 없음·볼 수 없음 `REPORT404-1` "신고할 대상을 찾을 수 없습니다."
            - 내 글·나 자신 `REPORT400-2` "자신의 글이나 계정은 신고할 수 없습니다."
            - 탈퇴한 내 계정 `USER400-1`, 토큰 없음 401 `COMMON401`
            """)
    @PostMapping
    public ApiResponse<ReportResponseDTO.Create> report(@Valid @RequestBody ReportRequestDTO.Create request) {
        Long reporterId = AuthenticationUtil.getAuthenticatedUserId();
        try {
            return ApiResponse.onSuccess(reportService.report(reporterId, request));
        } catch (DataIntegrityViolationException e) {
            // 같은 신고를 거의 동시에 두 번 보내면 늦은 쪽이 유일 제약에 걸린다(그 트랜잭션은 롤백됨).
            // 새 트랜잭션으로 한 번만 다시 처리하면 앞 요청이 저장한 행을 보고 alreadyReported true로 답한다. 또 실패하면 그대로 낸다.
            log.info("[ReportController - report] 동시 신고 충돌, 한 번 더 처리. reporterId: {}", reporterId);
            return ApiResponse.onSuccess(reportService.report(reporterId, request));
        }
    }
}
