package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.service.TermsAgreementService;
import com.eatall.backend.web.dto.termsdto.TermsAgreementRequestDTO;
import com.eatall.backend.web.dto.termsdto.TermsAgreementResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 약관 동의 저장·조회 (#204). /api/user/** 아래라 로그인이 필요하다(SecurityConfig 변경 없음).
 * 가입·로그인(/api/user/authorize)과는 따로 부른다.
 */
@Slf4j
@Tag(name = "User", description = "유저 관련 API")
@RestController
@RequestMapping("/api/user/terms-agreements")
@RequiredArgsConstructor
public class TermsAgreementController {

    private final TermsAgreementService termsAgreementService;

    @Operation(summary = "약관 동의 저장", description = """
            가입 화면 등에서 사용자가 동의한 약관의 **종류와 판**을 서버 시각으로 저장합니다. 약관 글은 서버에 두지 않습니다.

            - 종류 `type`: `TERMS_OF_SERVICE`(이용약관), `PRIVACY_POLICY`(개인정보 처리방침), `AGE_OVER_14`(만 14세 이상 확인). 대소문자 무관.
            - 판 `version`: 앱이 정한 문자열(예: `2027-01-01`, `1.0`), 1~50자, 앞뒤 공백은 빼고 저장.
            - 같은 종류·판을 다시 보내면 새로 저장하지 않고 **처음 동의 시각을 그대로** 줍니다(여러 번 보내도 안전, 거의 동시에 두 번 보내도 둘 다 성공).
            - 판이 다르면 이력으로 새로 저장하고, 응답·조회는 종류별 **가장 최근 1개**만 줍니다.
            - 응답은 `GET /api/user/terms-agreements`와 같습니다(이번에 보내지 않은 종류의 기존 동의도 포함).
            - 동의가 없어도 가입·로그인·다른 API는 막지 않습니다(동의 강제는 앱 화면이 합니다).
            - 권장 흐름: `/api/user/authorize` 성공 직후 호출. 앱 시작 때 조회해 앱이 아는 현재 판과 다르면 다시 동의받아 호출.

            **오류** (실패도 HTTP 200 + `isSuccess:false`, 토큰 없음만 401)
            - 없는 종류가 하나라도 있으면 `TERMS400-1`, 이때 같은 요청의 다른 동의도 저장하지 않음
            - `agreements` 비었음 `VALIDATION400-3`, 10개 초과 `VALIDATION400-4`, `type`·`version` 빈 값 `VALIDATION400-2`, `version` 50자 초과 `VALIDATION400-4`
            - 탈퇴했거나 없는 사용자 `USER400-1`, 토큰 없음 401 `COMMON401`
            """)
    @PostMapping
    public ApiResponse<TermsAgreementResponseDTO.Agreements> agree(
            @Valid @RequestBody TermsAgreementRequestDTO.Agree request) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        try {
            return ApiResponse.onSuccess(termsAgreementService.agree(userId, request));
        } catch (DataIntegrityViolationException e) {
            // 같은 (사용자, 종류, 판)을 거의 동시에 두 번 보내면 늦은 쪽이 유일 제약에 걸린다(앞 트랜잭션은 롤백됨).
            // 새 트랜잭션으로 한 번만 다시 저장하면 앞 요청이 커밋한 행을 보고 멱등 처리한다. 또 실패하면 그대로 낸다.
            log.info("[TermsAgreementController - agree] 동시 저장 충돌, 한 번 더 저장. userId: {}", userId);
            return ApiResponse.onSuccess(termsAgreementService.agree(userId, request));
        }
    }

    @Operation(summary = "내 약관 동의 조회", description = """
            내가 동의한 약관을 종류별 **가장 최근 1개**씩 줍니다(`type`, `version`, `agreedAt`).
            순서는 `TERMS_OF_SERVICE`, `PRIVACY_POLICY`, `AGE_OVER_14`. 동의한 적 없는 종류는 빠지고, 하나도 없으면 빈 배열입니다.
            `agreedAt`은 그 판에 처음 동의한 서버 시각(시간대 표시 없는 ISO-8601, 소수 초가 붙을 수 있음)입니다.

            **오류**: 탈퇴했거나 없는 사용자 `USER400-1`(HTTP 200), 토큰 없음 401 `COMMON401`
            """)
    @GetMapping
    public ApiResponse<TermsAgreementResponseDTO.Agreements> getMyAgreements() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return ApiResponse.onSuccess(termsAgreementService.getMyAgreements(userId));
    }
}
