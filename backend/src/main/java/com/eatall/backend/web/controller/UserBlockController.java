package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.service.UserBlockService;
import com.eatall.backend.web.dto.blockdto.UserBlockResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 사용자 차단·풀기·목록 (#204). /api/user/** 아래라 로그인이 필요하다(SecurityConfig 변경 없음).
 */
@Slf4j
@Tag(name = "User", description = "유저 관련 API")
@RestController
@RequestMapping("/api/user/blocks")
@RequiredArgsConstructor
public class UserBlockController {

    private final UserBlockService userBlockService;

    @Operation(summary = "사용자 차단", description = """
            `userId` 사용자를 차단합니다. 한 방향이며 상대에게 알리지 않습니다.

            **차단하면 (나에게만)**
            - 그 사람의 리뷰가 마커별 리뷰 목록·`totalReviews`에서 빠지고, 리뷰 상세는 `REVIEW400-1`(없음과 같음)이 됩니다.
            - 같은 지도 멤버 목록·마커 `createUserName`·내 지도 목록 소유자 칸에서 이름이 `"차단한 사용자"`, 사진이 `null`로 바뀝니다.
              `userId`·`createUserId`는 그대로이고 멤버 목록에는 `blockedByMe: true`가 붙습니다. 지도 참여는 바뀌지 않습니다(누구도 강퇴되지 않음).
            - 그 사람이 쓴 리뷰·마커 알림(`REVIEW_CREATED`·`MARKER_CREATED`)이 오지 않습니다.
            - 마커 카드의 `reviewCount`·좋아요·싫어요 수는 그대로라 리뷰 목록 개수와 다를 수 있습니다.

            **그 사람은**
            - 나를 지도에 초대하거나 내 지도에 참여 요청할 수 없습니다(`MAP_INVITATION400-6`). 내 지도 초대 링크 참여는 `MAP_INVITE_LINK400-4`.
            - 이미 나에게 보내 둔 대기 중 초대·참여 요청은 이 요청에서 거절로 닫힙니다(알림 없음). 내가 보낸 초대는 그대로입니다.
            - 내가 그 사람을 초대하거나 그 사람 지도에 요청하는 것은 막지 않습니다.

            **응답**: `blockedUserId`, `blockedAt`. 이미 차단했으면 처음 차단 시각으로 성공합니다(여러 번 보내도 안전).

            **오류** (실패도 HTTP 200 + `isSuccess:false`, 토큰 없음만 401)
            - 자기 자신 `BLOCK400-1`, 없는 사용자(또는 탈퇴한 내 계정) `USER400-1`, 토큰 없음 401 `COMMON401`
            """)
    @PostMapping("/{userId}")
    public ApiResponse<UserBlockResponseDTO.Block> block(@PathVariable("userId") Long userId) {
        Long blockerId = AuthenticationUtil.getAuthenticatedUserId();
        try {
            return ApiResponse.onSuccess(userBlockService.block(blockerId, userId));
        } catch (DataIntegrityViolationException e) {
            // 같은 차단을 거의 동시에 두 번 보내면 늦은 쪽이 유일 제약에 걸린다(그 트랜잭션은 롤백됨).
            // 새 트랜잭션으로 한 번만 다시 처리하면 앞 요청이 커밋한 행을 보고 멱등 처리한다. 또 실패하면 그대로 낸다.
            log.info("[UserBlockController - block] 동시 차단 충돌, 한 번 더 처리. blockerId: {}", blockerId);
            return ApiResponse.onSuccess(userBlockService.block(blockerId, userId));
        }
    }

    @Operation(summary = "사용자 차단 풀기", description = """
            `userId` 사용자 차단을 풉니다. 차단하지 않은 사람이어도 성공합니다(여러 번 보내도 안전).
            풀면 리뷰·이름·알림이 다시 보이고 그 사람이 다시 초대·참여 요청할 수 있습니다. 차단 때 거절로 닫힌 초대·참여 요청은 되살아나지 않습니다
            (닫힌 참여 요청은 기존 규칙대로 거절 뒤 24시간이 지나야 다시 보낼 수 있음).

            **오류**: 탈퇴한 내 계정 `USER400-1`(HTTP 200), 토큰 없음 401 `COMMON401`
            """)
    @DeleteMapping("/{userId}")
    public ApiResponse<SuccessStatus> unblock(@PathVariable("userId") Long userId) {
        userBlockService.unblock(AuthenticationUtil.getAuthenticatedUserId(), userId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(summary = "내가 차단한 사용자 목록", description = """
            내가 차단한 사용자를 차단 시각 최신순으로 줍니다. 페이지 없음. 항목: `userId`, `nickname`, `profileImage`, `blockedAt`.
            이 목록은 이름·사진을 가리지 않습니다(누구인지 보고 풀 수 있게). 없으면 `blockedUsers: []`.

            **오류**: 탈퇴한 내 계정 `USER400-1`(HTTP 200), 토큰 없음 401 `COMMON401`
            """)
    @GetMapping
    public ApiResponse<UserBlockResponseDTO.BlockedUsers> getBlockedUsers() {
        return ApiResponse.onSuccess(userBlockService.getBlockedUsers(AuthenticationUtil.getAuthenticatedUserId()));
    }
}
