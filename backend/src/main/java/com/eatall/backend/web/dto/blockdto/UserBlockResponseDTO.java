package com.eatall.backend.web.dto.blockdto;

import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

public class UserBlockResponseDTO {

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserBlockResponseDTO_Block", description = "차단 결과 (#204)")
    public static class Block {
        @Schema(description = "차단한 사용자 id", example = "12")
        private Long blockedUserId;

        @Schema(description = "처음 차단한 서버 시각(이미 차단했으면 처음 시각 그대로). 시간대 표시 없는 ISO-8601, 소수 초가 붙을 수 있음",
                example = "2026-12-30T15:20:11")
        private LocalDateTime blockedAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserBlockResponseDTO_BlockedUsers", description = "내가 차단한 사용자 목록 (#204)")
    public static class BlockedUsers {
        @Schema(description = "차단 시각 최신순. 없으면 빈 배열")
        private List<BlockedUser> blockedUsers;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "UserBlockResponseDTO_BlockedUser")
    public static class BlockedUser {
        @Schema(description = "차단한 사용자 id", example = "12")
        private Long userId;

        @Schema(description = "차단한 사용자의 원래 닉네임(이 목록은 가리지 않음)", example = "먹보")
        private String nickname;

        @Schema(description = "차단한 사용자의 프로필 이미지 정보(다른 응답의 profileImage와 같은 형태)")
        private UserResponseDTO.ProfileImageInfo profileImage;

        @Schema(description = "차단한 서버 시각(시간대 표시 없는 ISO-8601, 소수 초가 붙을 수 있음)", example = "2026-12-30T15:20:11")
        private LocalDateTime blockedAt;
    }
}
