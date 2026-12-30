package com.eatall.backend.web.dto.reportdto;

import com.eatall.backend.domain.enums.ReportAction;
import com.eatall.backend.domain.enums.ReportReason;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

public class ReportResponseDTO {

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportResponseDTO_Create", description = "신고 결과 (#204)")
    public static class Create {
        @Schema(description = "신고 번호. 같은 대상을 이미 신고해 처리 대기 중이면 그 신고 번호", example = "101")
        private Long reportId;

        @Schema(description = "같은 대상을 이미 신고해 처리 대기 중이었으면 true(이번 이유·덧붙임은 저장하지 않음). 처음이거나 처리된 신고를 다시 했으면 false",
                example = "false")
        private Boolean alreadyReported;

        @Schema(description = "신고 시각(서버, 시간대 표시 없는 ISO-8601, 소수 초가 붙을 수 있음). alreadyReported true면 처음 신고 시각",
                example = "2026-12-30T15:20:11")
        private LocalDateTime reportedAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportResponseDTO_AdminReport", description = "관리자 신고 목록 항목 (#204)")
    public static class AdminReport {
        private Long reportId;
        private ReportTargetType targetType;
        private Long targetId;
        private ReportReason reason;
        @Schema(nullable = true)
        private String detail;
        private ReportStatus status;

        @Schema(description = "신고자 id. 신고자가 탈퇴했으면 null", nullable = true)
        private Long reporterId;
        @Schema(description = "신고자 닉네임. 신고자가 탈퇴했으면 \"존재하지 않는 회원입니다\"")
        private String reporterNickname;

        @Schema(description = "신고 시각(처리된 신고를 다시 했으면 다시 한 시각)")
        private LocalDateTime reportedAt;

        @Schema(description = "대상의 작성자·만든 사람·소유자·사용자 본인 id(신고 시점). 없으면 null", nullable = true)
        private Long targetUserId;

        @Schema(description = "신고 당시 대상 내용. 리뷰 {content, imageUrls, liked, disliked, markerId, markerName, mapId, authorId, authorNickname}, "
                + "마커 {name, roadAddress, foodCategory, mapId, creatorId, creatorNickname}, 지도 {title, description, thumbnailUrl, ownerId, ownerNickname}, "
                + "사용자 {nickname, profileImageUrl, customImageType}. 리뷰 본문은 5000자까지만 담고 잘렸으면 contentTruncated true",
                nullable = true)
        private java.util.Map<String, Object> targetSnapshot;

        @Schema(description = "대상이 지금도 DB에 있는지(지운 마커도 행이 있으면 true)")
        private Boolean targetExists;

        @Schema(description = "같은 대상의 처리 대기 신고 수(이 신고 포함, 처리됐으면 다른 사람들의 대기 수)")
        private Long pendingReportCountForTarget;

        @Schema(nullable = true)
        private ReportAction action;
        @Schema(nullable = true)
        private String adminMemo;
        @Schema(description = "처리한 관리자 id", nullable = true)
        private Long processedBy;
        @Schema(nullable = true)
        private LocalDateTime processedAt;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportResponseDTO_AdminReportList", description = "관리자 신고 목록 (#204)")
    public static class AdminReportList {
        private List<AdminReport> reports;
        private Integer page;
        private Integer size;
        private Long totalElements;
        private Integer totalPages;
        private Boolean hasNext;
    }

    @Getter
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(name = "ReportResponseDTO_Resolve", description = "관리자 신고 처리 결과 (#204)")
    public static class Resolve {
        private Long reportId;

        @Schema(description = "RESOLVED(REMOVE·REMOVE_PICTURES) 또는 DISMISSED(DISMISS)")
        private ReportStatus status;

        private ReportAction action;

        @Schema(description = "이번에 함께 닫은 같은 대상의 대기 신고 수(이 신고 포함)", example = "3")
        private Integer closedReportCount;

        @Schema(description = "처리할 때 대상이 있었는지. false면 이미 지워져 내리기 없이 닫음")
        private Boolean targetFound;

        @Schema(description = "REMOVE_PICTURES로 지운 사진 수(리뷰 사진 수, 지도·프로필은 0 또는 1). 다른 조치는 null", nullable = true)
        private Integer removedPictureCount;
    }
}
