package com.eatall.backend.web.dto.noticedto;

import com.eatall.backend.domain.enums.NoticeChangeKind;
import com.eatall.backend.domain.enums.NoticeType;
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
        @Schema(description = "공지 종류 UPDATE / NOTICE (#214). 이 기능 전에 올린 공지는 NOTICE")
        private NoticeType type;
        @Schema(description = "변화 개수 (#214). NOTICE는 0")
        private int changeCount;
        @Schema(description = "그 업데이트가 들어간 앱 버전 (#214). 없으면 null", nullable = true)
        private String appVersion;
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
        @Schema(description = "제목. UPDATE에서 관리자가 비워 보냈으면 첫 변화 text")
        private String title;
        @Schema(description = "본문. 줄바꿈(\\n)을 그대로 보존. UPDATE는 비어 있을 수 있고 그때는 null이 아닌 빈 문자열(\"\")")
        private String content;
        private LocalDateTime createdAt;
        private LocalDateTime updatedAt;
        @Schema(description = "공지 종류 UPDATE / NOTICE (#214). 이 기능 전에 올린 공지는 NOTICE")
        private NoticeType type;
        @Schema(description = "그 업데이트가 들어간 앱 버전 (#214). 없으면 null", nullable = true)
        private String appVersion;
        @Schema(description = "변화 목록 (#214). 관리자가 정한 순서 그대로(kind로 다시 정렬하지 않음). NOTICE는 빈 배열")
        private List<Change> changes;
    }

    /** 업데이트 공지 변화 한 줄 (#214) */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_Change")
    public static class Change {
        @Schema(description = "변화 종류 NEW(새 기능) / BETTER(개선) / FIXED(고침)")
        private NoticeChangeKind kind;
        @Schema(description = "변화 내용 (1~40자)")
        private String text;
        @Schema(description = "덧붙임 (없으면 null)", nullable = true)
        private String note;
        @Schema(description = "밝은 화면 그림 주소 (없으면 null). 리뷰 사진과 같은 주소(GET /api/reviews/images/{filename})라 로그인 토큰을 붙여 받는다",
                nullable = true)
        private String imageUrl;
        @Schema(description = "어두운 화면 그림 주소 (없으면 null, 받는 방법은 imageUrl과 같음)", nullable = true)
        private String imageDarkUrl;
    }

    /** 공지 그림 올리기 결과 (#214) */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "NoticeResponseDTO_Image")
    public static class Image {
        @Schema(description = "올린 그림 주소. 공지 작성·수정 changes[].imageUrl 또는 imageDarkUrl에 그대로 넣는다. 로그인 토큰을 붙여 열린다",
                example = "/api/reviews/images/notice_3f2c9a1e-1111-2222-3333-444455556666.png")
        private String imageUrl;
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
