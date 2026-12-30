package com.eatall.backend.web.dto.noticedto;

import com.eatall.backend.domain.entity.Notice;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

public class NoticeRequestDTO {

    /** 공지 작성·수정(전체 교체) 요청 */
    @Getter
    @Setter
    @NoArgsConstructor
    @Schema(name = "NoticeRequestDTO_Upsert", description = "공지 작성·수정 요청. 수정은 제목·본문 전체를 바꾼다.")
    public static class Upsert {
        @Schema(description = "제목 (1~100자, 앞뒤 공백은 지우고 저장)", example = "1월 정기 점검 안내")
        @NotBlank(message = "공지 제목을 입력해 주세요.")
        @Size(max = Notice.TITLE_MAX_LENGTH, message = "공지 제목은 100자 이하로 입력해 주세요.")
        private String title;

        @Schema(description = "본문 (1~5000자, 줄바꿈 포함 받은 그대로 저장)", example = "안녕하세요.\n1월 5일 점검이 있습니다.")
        @NotBlank(message = "공지 본문을 입력해 주세요.")
        @Size(max = Notice.CONTENT_MAX_LENGTH, message = "공지 본문은 5000자 이하로 입력해 주세요.")
        private String content;
    }
}
