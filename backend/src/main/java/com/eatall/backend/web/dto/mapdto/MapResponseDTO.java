package com.eatall.backend.web.dto.mapdto;

import com.eatall.backend.domain.enums.*;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public class MapResponseDTO {

    static final String THUMBNAIL_URL_DESCRIPTION = "지도 대표 사진 주소. 없으면 null. 리뷰 사진과 같은 주소(GET /api/reviews/images/{filename})로, "
            + "리뷰 사진처럼 로그인 토큰을 붙여 엽니다. 사진을 바꾸거나 지우면 옛 주소는 열리지 않습니다 (#197)";

    /** 지도 생성 결과 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_Create")
    public static class Create{
        private Long mapId;
        private String title;
        private String description;
        private Long createUserId;
        private LocalDateTime createdAt;
    }

    /** 지도 제목 수정 결과 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_UpdateTitle")
    public static class UpdateTitle {
        private Long mapId;
        private String title;
    }

    /** 지도 설명 수정 결과 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_UpdateDescription")
    public static class UpdateDescription {
        private Long mapId;
        private String description;
    }

    /** 지도 초대 대상 단일 사용자 정보 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteUser")
    public static class InviteUser {
        private Long mapInvitationId;
        private Long mapId;
        private Long receiverId;
        private String nickname;
        private InvitationStatus status; // PENDING으로 시작
    }

    /** 지도 초대 대상 사용자 리스트 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteUsers")
    public static class InviteUsers {
        private List<InviteUser> invitations;
    }

    /** 특정 지도에 참여 중인 사용자 전체 목록 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchMembers")
    public static class SearchMembers{
        private Long mapId;
        private List<SearchMember> members;
    }

    /** 지도 참여자 단일 정보 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchMember")
    public static class SearchMember{
        private Long userId;
        private String nickname;

        @Schema(description = "사용자 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo profileImage;

        @Schema(description = "이 멤버의 지도 권한 (READ/EDIT/ALL). 멤버 삭제 응답의 authority와 같은 값이며, 저장된 값이 없으면 null (#137)", example = "READ")
        private MapAuthority authority;

        @Schema(description = "내가 이 멤버를 차단했는지 (#204). true면 nickname은 '차단한 사용자', profileImage는 null로 가려서 준다(userId·authority는 그대로). "
                + "내 항목과 차단하지 않은 멤버는 false", example = "false")
        private boolean blockedByMe;
    }

    /** 지도에서 제거된 단일 사용자 정보 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_RemoveMember")
    public static class RemoveMember{
        private Long userId;
        private String nickname;

        @Schema(description = "사용자 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo profileImage;
        private MapAuthority authority;
    }


    /** 지도에서 제거된 사용자 리스트 응답 DTO */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_RemoveMembers")
    public static class RemoveMembers{
        private Long mapId;
        private List<RemoveMember> members;
    }

    /**
     * 특정 지도에 대한 소유자 단일 정보 DTO
     * ex) 소유자의 id, 닉네임, 프로필 이미지 포함
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchOwner")
    public static class SearchOwner{
        private Long userId;
        private String nickname;

        @Schema(description = "사용자 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo profileImage;
    }

    /**
     * 특정 지도에 대한 소유자 리스트 응답 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchOwners")
    public static class SearchOwners{
        private List<SearchOwner> owners;
    }

    /**
     * 내 지도 목록(소유하거나 참여 중인 지도)의 단일 정보 DTO
     * ex) 지도 제목, 설명, 지도 소유자 정보 포함 (#182)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchMap")
    public static class SearchMap {
        private Long mapId;
        private String title;
        private String description;
        @Schema(description = "지도 소유자 닉네임. 내가 만든 지도(host=true)면 내 닉네임. 소유자가 없는 지도(탈퇴 등)면 '존재하지 않는 회원입니다' (#182)")
        private String nickname;

        @Schema(description = "지도 소유자 프로필 이미지 정보. 내가 만든 지도(host=true)면 내 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다. 소유자가 없는 지도(탈퇴 등)면 null (#182)")
        private UserResponseDTO.ProfileImageInfo profileImage;
        private Long markerCount;
        private Long participantCount;
        private GroupCategory groupCategory;
        private PlaceCategory placeCategory;
        private boolean host;
        private String createdAt;

        @Schema(description = "로그인한 사용자의 이 지도 권한 (READ/EDIT/ALL). 저장된 값이 없으면 null (#137)", example = "ALL")
        private MapAuthority myAuthority;

        @Schema(description = THUMBNAIL_URL_DESCRIPTION, nullable = true, example = "/api/reviews/images/map_3f2c9a1e-0000-0000-0000-000000000000.jpg")
        private String thumbnailUrl;

        @Schema(description = "다른 사람이 이 지도를 찾을 수 있는지 (#221). true면 남의 지도 목록·소유자 찾기에 나오고 참여 요청을 받는다. "
                + "처음 값 false. 소유자만 PATCH /api/map/{mapId}/discoverable로 바꾼다(멤버에게도 값은 내려감)", example = "false")
        private boolean discoverable;
    }

    /**
     * 내 지도 목록(소유하거나 참여 중인 지도) 응답 DTO
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_SearchMaps")
    public static class SearchMaps{
        private List<SearchMap> maps;
    }

    /**
     * 특정 소유자의 지도 단일 정보 DTO (#136)
     * 지도 필드는 SearchMap과 같은 이름·타입·형식이며, 조회자의 참여 여부와 참여 요청 상태를 더한다.
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_OwnerMap")
    public static class OwnerMap {
        private Long mapId;
        private String title;

        @Schema(description = "지도 설명. 남의 지도 목록에서는 항상 null입니다(필드는 구버전 앱 호환을 위해 유지, #221)", nullable = true)
        private String description;
        private Long markerCount;
        private Long participantCount;
        private GroupCategory groupCategory;
        private PlaceCategory placeCategory;

        @Schema(description = "지도 생성일 (yyyy.MM.dd)", example = "2026.11.30")
        private String createdAt;

        @Schema(description = "조회한 사용자가 이 지도에 이미 참여 중인지 (OWNER·MEMBER 모두 true)")
        private boolean joined;

        @Schema(description = "조회한 사용자가 소유자에게 보낸 참여 요청(POST /api/map/{mapId}/share) 상태. "
                + "요청이 없거나, 거절된 지 24시간이 지나 다시 요청할 수 있으면 NONE (#221). 거절 24시간 안이면 DECLINED")
        private MapJoinRequestStatus requestStatus;

        @Schema(description = "지도 대표 사진 주소. 없으면 null. 이 목록에는 소유자가 찾기를 켠 지도만 나오므로 사진 주소를 준다 "
                + "(#221. #209~#221 사이에는 항상 null). 리뷰 사진처럼 로그인 토큰을 붙여 엽니다", nullable = true)
        private String thumbnailUrl;

        @Schema(description = "거절된 참여 요청을 다시 보낼 수 있는 시각 (ISO-8601, 시간대 없는 서버 시각, 소수 초가 붙을 수 있음). "
                + "requestStatus가 DECLINED(거절 24시간 안)일 때만 값이 있고 = 거절 시각 + 24시간. 그 밖에는 null (#221)",
                nullable = true, example = "2026-12-31T10:15:30")
        private LocalDateTime requestRetryAvailableAt;
    }

    /**
     * 지도 대표 사진 올리기·지우기 응답 DTO (#197)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_Thumbnail")
    public static class Thumbnail {
        private Long mapId;

        @Schema(description = THUMBNAIL_URL_DESCRIPTION, nullable = true, example = "/api/reviews/images/map_3f2c9a1e-0000-0000-0000-000000000000.jpg")
        private String thumbnailUrl;
    }

    /**
     * 특정 소유자의 지도 목록 응답 DTO (#136)
     * 머리에 소유자 정보, maps에 그 사용자가 OWNER인 지도 목록 (최신 생성 순)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_OwnerMaps")
    public static class OwnerMaps {
        private Long ownerId;
        private String nickname;

        @Schema(description = "소유자 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo profileImage;
        private List<OwnerMap> maps;
    }

    /**
     * 받은 대기 중 초대 한 건 (#177)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_ReceivedInvitation")
    public static class ReceivedInvitation {
        @Schema(description = "초대 id. 수락 GET /api/map/{mapInvitationId}/accept, 거절 GET /api/map/{mapInvitationId}/reject에 쓴다", example = "31")
        private Long mapInvitationId;
        private Long mapId;

        @Schema(description = "지도 이름", example = "성수 맛집")
        private String title;
        private String description;

        @Schema(description = "삭제되지 않은 마커 수")
        private Long markerCount;

        @Schema(description = "지도 참여자 수 (소유자 포함)")
        private Long participantCount;

        @Schema(description = "초대한 사람 id")
        private Long inviterId;

        @Schema(description = "초대한 사람 닉네임")
        private String inviterNickname;

        @Schema(description = "초대한 사람 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo inviterProfileImage;

        @Schema(description = "초대를 받은 시각 (ISO-8601). 거절·강퇴 뒤 다시 초대받았으면 다시 초대받은 시각", example = "2026-12-26T17:56:03")
        private LocalDateTime invitedAt;
    }

    /**
     * 받은 대기 중 초대 목록 응답 DTO (#177). 받은 시각 최신순
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_ReceivedInvitations")
    public static class ReceivedInvitations {
        private List<ReceivedInvitation> invitations;
    }

    /**
     * 지도 소유자가 받은 대기 중 참여 요청 한 건 (#198)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_ReceivedJoinRequest")
    public static class ReceivedJoinRequest {
        @Schema(description = "참여 요청 id. 수락 GET /api/map/{mapInvitationId}/accept, 거절 GET /api/map/{mapInvitationId}/reject에 쓴다", example = "31")
        private Long mapInvitationId;
        private Long mapId;

        @Schema(description = "지도 이름", example = "성수 맛집")
        private String title;

        @Schema(description = "요청한 사람 id")
        private Long requesterId;

        @Schema(description = "요청한 사람 닉네임")
        private String requesterNickname;

        @Schema(description = "요청한 사람 프로필 이미지 정보. imageSource로 CUSTOM/UPLOADED를 구분하며, UPLOADED는 업로드 파일과 외부 URL 이미지를 모두 포함합니다.")
        private UserResponseDTO.ProfileImageInfo requesterProfileImage;

        @Schema(description = "마지막으로 요청한 시각 (ISO-8601, 시간대 없음). 거절·강퇴 뒤 다시 요청하면 그 시각", example = "2026-12-29T10:15:30")
        private LocalDateTime requestedAt;
    }

    /**
     * 지도 소유자가 받은 대기 중 참여 요청 목록 응답 DTO (#198). 요청 시각 최신순
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_ReceivedJoinRequests")
    public static class ReceivedJoinRequests {
        private List<ReceivedJoinRequest> joinRequests;
    }

    /**
     * 지도 초대 링크 (#201). 만들기·지금 링크 조회·끄기 응답.
     * 쓸 수 있는 링크가 없으면(끔·만료·만든 적 없음) active=false이고 나머지는 null이다.
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteLink")
    public static class InviteLink {
        @Schema(description = "지금 쓸 수 있는 링크가 있으면 true. false면 token·inviteUrl·expiresAt·createdAt은 null", example = "true")
        private Boolean active;

        @Schema(description = "링크 값(43자, A-Z a-z 0-9 - _). 지도 번호를 담지 않는다. 정보 조회·참여 API 경로에 쓴다",
                nullable = true, example = "q3Zc9yS1mVb0eXk2pR7tLwA4hN8uJ6dF5gHs-ZxY_Qo")
        private String token;

        @Schema(description = "공유할 링크 주소 = 서버 설정 값(기본 https://mateatall.com/invite/) + token. 앱 링크 설정이 정해지면 앞부분이 바뀔 수 있다",
                nullable = true, example = "https://mateatall.com/invite/q3Zc9yS1mVb0eXk2pR7tLwA4hN8uJ6dF5gHs-ZxY_Qo")
        private String inviteUrl;

        @Schema(description = "끝나는 시각 (ISO-8601, 시간대 없음). 만든 시각 + 7일(서버 설정), 다시 만들기를 불러도 늘어나지 않는다",
                nullable = true, example = "2027-01-06T21:00:00")
        private LocalDateTime expiresAt;

        @Schema(description = "링크를 만든 시각 (ISO-8601, 시간대 없음, 소수 초가 붙을 수 있음)", nullable = true, example = "2026-12-30T21:00:00")
        private LocalDateTime createdAt;
    }

    /**
     * 초대 링크로 본 지도 정보 (#201). 로그인 없이 볼 수 있으므로 지도 번호·지도 사진 주소·소유자 id·멤버 목록·권한은 넣지 않는다.
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteLinkInfo")
    public static class InviteLinkInfo {
        @Schema(description = "지도 이름", example = "성수 맛집")
        private String mapTitle;

        @Schema(description = "지도 설명. 없으면 null", nullable = true, example = "회사 근처 점심")
        private String mapDescription;

        @Schema(description = "지도 소유자 닉네임. 소유자가 없으면 '존재하지 않는 회원입니다'", example = "먹보")
        private String ownerNickname;

        @Schema(description = "지도 소유자 프로필 이미지 정보(지도 목록과 같은 모양). 소유자가 없으면 null", nullable = true)
        private UserResponseDTO.ProfileImageInfo ownerProfileImage;

        @Schema(description = "삭제되지 않은 마커 수", example = "12")
        private Long markerCount;

        @Schema(description = "지도 참여자 수 (소유자 포함)", example = "3")
        private Long participantCount;

        @Schema(description = "링크가 끝나는 시각 (ISO-8601, 시간대 없음)", example = "2027-01-06T21:00:00")
        private LocalDateTime expiresAt;
    }

    /**
     * 초대 링크로 참여 성공 응답 (#201)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteLinkJoin")
    public static class InviteLinkJoin {
        @Schema(description = "참여한 지도 id", example = "42")
        private Long mapId;

        @Schema(description = "받은 권한 = 지도 기본 권한 (READ/EDIT/ALL)", example = "READ")
        private MapAuthority authority;
    }

    /**
     * 지도 찾기 허용 켜기·끄기 응답 DTO (#221)
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_Discoverable")
    public static class Discoverable {
        private Long mapId;

        @Schema(description = "바꾼 뒤 값", example = "true")
        private boolean discoverable;
    }

    /**
     * 초대 링크 참여 때 이미 멤버인 경우 실패 응답(MAP_PARTICIPANT400-2)의 result (#201). 로그인한 본인에게만 지도 번호를 준다.
     */
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    @Schema(name = "MapResponseDTO_InviteLinkAlreadyMember")
    public static class InviteLinkAlreadyMember {
        @Schema(description = "이미 참여 중인 지도 id", example = "42")
        private Long mapId;
    }
}
