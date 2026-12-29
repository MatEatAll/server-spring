package com.eatall.backend.web.dto.noticedto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

public class NoticeResponseDTO {

    /** 공지 목록 항목 (본문 없음) */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_Summary")
    public static class Summary {
        @Schema(description = "공지 번호 (DB 번호, 중간에 빠진 번호가 있을 수 있음)")
        private Long noticeId;
        private String title;
        @Schema(description = "올린 시각 (수정해도 바뀌지 않음)")
        private LocalDateTime createdAt;
    }

    /** 공지 목록 (최신순, 오프셋 페이지) */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_NoticeList")
    public static class NoticeList {
        private List<Summary> notices;
        @Schema(description = "요청한 쪽 번호 (0부터)")
        private int page;
        @Schema(description = "한 쪽 크기 (1~50)")
        private int size;
        private long totalElements;
        private int totalPages;
        private boolean hasNext;
    }

    /** 공지 상세 (작성·수정 응답도 같은 모양) */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_Detail")
    public static class Detail {
        private Long noticeId;
        private String title;
        @Schema(description = "본문. 줄바꿈(\\n)을 그대로 보존")
        private String content;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
    }

    /** 공지 삭제 결과 */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_Deleted")
    public static class Deleted {
        private Long noticeId;
    }
}
