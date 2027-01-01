package com.eatall.backend.web.dto.mapdto;

import com.eatall.backend.domain.enums.GroupCategory;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.PlaceCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.util.List;

public class MapRequestDTO {

    /**
     * 지도 생성 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_Create", description = "지도 생성 요청")
    public static class Create{
        @NotBlank(message = "지도 제목은 필수입니다.")
        @Size(max = 100, message = "지도 제목은 100자 이하여야 합니다.")
        private String title;

        @NotBlank(message = "지도 설명은 필수입니다.")
        @Size(max = 500, message = "지도 설명은 500자 이하여야 합니다.")
        private String description;

        private GroupCategory groupCategory;
        private PlaceCategory placeCategory;

        @NotNull(message = "기본 멤버 권한은 필수입니다.")
        private MapAuthority defaultAuthority;
    }

    /**
     * 지도 제목 수정 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_UpdateTitle")
    public static class UpdateTitle {
        private String title;
    }

    /**
     * 지도 설명 수정 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_UpdateDescription")
    public static class UpdateDescription {
        private String description;
    }

    /**
     * 유저 초대 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_Invite")
    public static class Invite {
        private List<Long> userIds;
    }

    /**
     * 권한 변경 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_UpdateAuthority")
    public static class UpdateAuthority{
        private List<Long> userIds;
        private MapAuthority mapAuthority;
    }

    /**
     * 지도 멤버 삭제 요청 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_RemoveMembers")
    public static class RemoveMembers{
        private List<Long> userIds;
    }

    /**
     * 지도 찾기 허용 켜기·끄기 요청 DTO (#221)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapRequestDTO_UpdateDiscoverable", description = "지도 찾기 허용 켜기·끄기 요청")
    public static class UpdateDiscoverable {
        @Schema(description = "true면 다른 사람이 찾을 수 있게(남의 지도 목록·소유자 찾기에 나오고 참여 요청을 받음), false면 끔", example = "true")
        @NotNull(message = "찾기 허용 여부는 필수입니다.")
        private Boolean discoverable;
    }
}
