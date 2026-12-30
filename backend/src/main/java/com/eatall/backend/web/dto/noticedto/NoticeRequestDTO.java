package com.eatall.backend.web.dto.noticedto;

import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.domain.entity.NoticeChange;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

public class NoticeRequestDTO {

    public static final int MAX_CHANGES = 20;

    /**
     * 공지 작성·수정(전체 교체) 요청.
     * #214: type·appVersion·changes를 더했다. 제목·본문 필수 여부는 종류마다 달라 서비스가 검사한다
     * (NOTICE의 빈 제목·빈 본문은 전과 같은 VALIDATION400-2와 같은 문구).
     * type·kind는 모르는 값을 우리 형식(VALIDATION400-5)으로 돌려주려고 enum이 아닌 문자열 + @Pattern으로 받는다.
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @Schema(name = "NoticeRequestDTO_Upsert", description = "공지 작성·수정 요청. 수정은 모든 값을 전체 교체한다(변화 목록·그림 포함). "
            + "type 생략 = NOTICE(지금 관리자 웹 요청 {title, content}는 그대로 동작).")
    public static class Upsert {
        @Schema(description = "공지 종류: UPDATE(업데이트 소식) / NOTICE(일반 공지). 생략·null이면 NOTICE. 그 밖 값은 VALIDATION400-5",
                allowableValues = {"UPDATE", "NOTICE"}, example = "UPDATE", nullable = true)
        @Pattern(regexp = "UPDATE|NOTICE", message = "공지 종류는 UPDATE 또는 NOTICE만 쓸 수 있습니다.")
        private String type;

        @Schema(description = "제목 (최대 100자, 앞뒤 공백은 지우고 저장). NOTICE는 필수(비면 VALIDATION400-2). "
                + "UPDATE는 비우면 첫 변화 text로 채우고, 보내면 보낸 값 그대로 저장", example = "1월 정기 점검 안내")
        @Size(max = Notice.TITLE_MAX_LENGTH, message = "공지 제목은 100자 이하로 입력해 주세요.")
        private String title;

        @Schema(description = "본문 (최대 5000자, 줄바꿈 포함 받은 그대로 저장). NOTICE는 필수(비면 VALIDATION400-2). "
                + "UPDATE는 생략 가능하며 비우면 빈 문자열(\"\")로 저장", example = "안녕하세요.\n1월 5일 점검이 있습니다.")
        @Size(max = Notice.CONTENT_MAX_LENGTH, message = "공지 본문은 5000자 이하로 입력해 주세요.")
        private String content;

        @Schema(description = "그 업데이트가 들어간 앱 버전 (선택, 최대 20자, 앞뒤 공백 제거, 비우면 null). 형식은 검사하지 않음",
                example = "1.4.0", nullable = true)
        @Size(max = Notice.APP_VERSION_MAX_LENGTH, message = "앱 버전은 20자 이하로 입력해 주세요.")
        private String appVersion;

        @Schema(description = "변화 목록 (보낸 순서대로 저장·응답). UPDATE는 1~20개 필수(없으면 NOTICE400-2, 21개 이상 VALIDATION400-4). "
                + "NOTICE는 생략하거나 빈 배열(있으면 NOTICE400-3)")
        @Valid
        @Size(max = MAX_CHANGES, message = "변화는 20개까지 넣을 수 있습니다.")
        private List<Change> changes;
    }

    /** 업데이트 공지 변화 한 줄 (#214) */
    @Getter
    @Setter
    @NoArgsConstructor
    @Schema(name = "NoticeRequestDTO_Change", description = "업데이트 공지 변화 한 줄. 그림은 POST /api/admin/notices/images로 먼저 올리고 받은 imageUrl을 넣는다.")
    public static class Change {
        @Schema(description = "변화 종류: NEW(새 기능) / BETTER(개선) / FIXED(고침). 필수(없으면 VALIDATION400-1), 그 밖 값 VALIDATION400-5",
                allowableValues = {"NEW", "BETTER", "FIXED"}, example = "NEW")
        @NotNull(message = "변화 종류(kind)를 입력해 주세요.")
        @Pattern(regexp = "NEW|BETTER|FIXED", message = "변화 종류는 NEW, BETTER, FIXED만 쓸 수 있습니다.")
        private String kind;

        @Schema(description = "변화 내용 1~40자 (앞뒤 공백 제거, 글자 수는 Java 문자열 길이 기준이라 이모지는 2자로 셈). "
                + "비면 VALIDATION400-2, 41자 이상 VALIDATION400-4", example = "지도에 대표 사진을 달 수 있어요")
        @NotBlank(message = "변화 내용(text)을 입력해 주세요.")
        @Size(max = NoticeChange.TEXT_MAX_LENGTH, message = "변화 내용은 40자 이하로 입력해 주세요.")
        private String text;

        @Schema(description = "덧붙임 0~40자 (선택, 앞뒤 공백 제거, 비우면 null). 41자 이상 VALIDATION400-4",
                example = "지도 설정에서 바꿀 수 있어요", nullable = true)
        @Size(max = NoticeChange.NOTE_MAX_LENGTH, message = "덧붙임은 40자 이하로 입력해 주세요.")
        private String note;

        @Schema(description = "밝은 화면 그림 주소 (선택). POST /api/admin/notices/images 응답의 imageUrl만 받는다(아니면 NOTICE400-1). "
                + "수정 때 그림을 그대로 두려면 받았던 주소를 다시 넣는다", nullable = true,
                example = "/api/reviews/images/notice_3f2c9a1e-1111-2222-3333-444455556666.png")
        private String imageUrl;

        @Schema(description = "어두운 화면 그림 주소 (선택, 규칙은 imageUrl과 같음). 밝은 그림 없이 이것만 있어도 된다", nullable = true)
        private String imageDarkUrl;
    }
}
