package com.eatall.backend.converter;

import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapJoinRequestStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

public class MapConverter {
    /**
     * 지도 생성 응답 DTO 변환
     */
    public static MapResponseDTO.Create toCreateDTO(Map map, User user) {
        return MapResponseDTO.Create.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                .description(map.getDescription())
                .createUserId(user.getId())
                .createdAt(map.getCreatedAt())
                .build();
    }

    /**
     * 지도 제목 수정 응답 DTO 변환
     */
    public static MapResponseDTO.UpdateTitle toUpdateTitleDTO(Map map) {
        return MapResponseDTO.UpdateTitle.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                .build();
    }

    /**
     * 지도 설명 수정 응답 DTO 변환
     */
    public static MapResponseDTO.UpdateDescription toUpdateDescriptionDTO(Map map) {
                return MapResponseDTO.UpdateDescription.builder()
                .mapId(map.getId())
                .description(map.getDescription())
                .build();
    }

    /**
     * 여러 명의 사용자에게 지도 초대를 보낸 결과 응답 DTO 변환
     */
    public static MapResponseDTO.InviteUsers toInviteDTO(List<MapInvitation> invitations){

        List<MapResponseDTO.InviteUser> inviteResults = invitations.stream()
                .map(invitation -> MapResponseDTO.InviteUser.builder()
                        .mapInvitationId(invitation.getId())
                        .mapId(invitation.getMap().getId())
                        .receiverId(invitation.getReceiver().getId())
                        .nickname(invitation.getReceiver().getNickname())
                        .status(invitation.getStatus())
                        .build())
                .collect(Collectors.toList());

        return MapResponseDTO.InviteUsers.builder()
                .invitations(inviteResults)
                .build();
    }

    /**
     * 지도 참여 멤버 한 명의 정보 DTO 변환
     */
    public static MapResponseDTO.SearchMember toSearchMemberDTO(MapParticipation mapParticipation) {
        return toSearchMemberDTO(mapParticipation, false);
    }

    /**
     * 지도 참여 멤버 한 명의 정보 DTO 변환 (#204). 조회자가 차단한 멤버(blockedByMe)면 닉네임을 '차단한 사용자', 프로필 사진을 null로 가린다.
     * userId·authority는 그대로 둔다(앱이 차단 풀기 등에 씀).
     */
    public static MapResponseDTO.SearchMember toSearchMemberDTO(MapParticipation mapParticipation, boolean blockedByMe) {
        User user = mapParticipation.getUser();
        return MapResponseDTO.SearchMember.builder()
                .userId(user.getId())
                .nickname(blockedByMe ? UserConstant.BLOCKED_USER_NICKNAME : user.getNickname())
                .profileImage(blockedByMe ? null : UserConverter.toProfileImageInfo(user))
                .authority(mapParticipation.getAuthority())
                .blockedByMe(blockedByMe)
                .build();
    }

    /**
     * 지도 참여 멤버 전체 정보 DTO 변환
     */
    public static MapResponseDTO.SearchMembers toSearchMembersDTO(Long mapId, List<MapParticipation> mapParticipations) {
        return toSearchMembersDTO(mapId, mapParticipations, Set.of());
    }

    /**
     * 지도 참여 멤버 전체 정보 DTO 변환 (#204). blockedUserIds = 조회자가 차단한 사용자 id
     */
    public static MapResponseDTO.SearchMembers toSearchMembersDTO(Long mapId, List<MapParticipation> mapParticipations,
                                                                  Set<Long> blockedUserIds) {
        List<MapResponseDTO.SearchMember> members = mapParticipations.stream()
                .map(mp -> toSearchMemberDTO(mp, blockedUserIds.contains(mp.getUser().getId())))
                .collect(Collectors.toList());

        return MapResponseDTO.SearchMembers.builder()
                .mapId(mapId)
                .members(members)
                .build();
    }

    /**
     * 지도 멤버 삭제 시 응답 DTO 변환 (단일 멤버)
     */
    public static MapResponseDTO.RemoveMember toMembersDTO(MapParticipation mapParticipation){
        return MapResponseDTO.RemoveMember.builder()
                .userId(mapParticipation.getUser().getId())
                .nickname(mapParticipation.getUser().getNickname())
                .profileImage(UserConverter.toProfileImageInfo(mapParticipation.getUser()))
                .authority(mapParticipation.getAuthority())
                .build();
    }

    /**
     * 지도 멤버 삭제 시 응답 DTO 변환 (여러 멤버)
     */
    public static MapResponseDTO.RemoveMembers toRemoveMembersDTO(Long mapId, List<MapParticipation> mapParticipations) {
        List<MapResponseDTO.RemoveMember> members = mapParticipations.stream()
                .map(MapConverter::toMembersDTO)
                .collect(Collectors.toList());

        return MapResponseDTO.RemoveMembers.builder()
                .mapId(mapId)
                .members(members)
                .build();
    }

    /**
     * 지도 소유자 정보 DTO 변환
     */
    public static MapResponseDTO.SearchOwner toSearchMapOwnersDTO(User user) {
        return MapResponseDTO.SearchOwner.builder()
                .userId(user.getId())
                .nickname(user.getNickname())
                .profileImage(UserConverter.toProfileImageInfo(user))
                .build();
    }

    /**
     * 지도 목록 조회 응답 DTO
     * */
    public static MapResponseDTO.SearchMap toMapListDTO(
            Map map,
            String nickname,
            UserResponseDTO.ProfileImageInfo profileImage,
            boolean isHost,
            MapAuthority myAuthority,
            long markerCount,
            long participantCount
    ) {
        return MapResponseDTO.SearchMap.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                .description(map.getDescription())
                .nickname(nickname)
                .profileImage(profileImage)
                .host(isHost)
                .myAuthority(myAuthority)
                .markerCount(markerCount)
                .participantCount(participantCount)
                .placeCategory(map.getLocation_category())
                .groupCategory(map.getGroup_category())
                .createdAt(map.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy.MM.dd"))
                )
                .thumbnailUrl(map.getThumbnailUrl())
                .discoverable(map.isDiscoverable())
                .build();
    }

    /**
     * 특정 소유자의 지도 단일 정보 DTO (#136)
     */
    public static MapResponseDTO.OwnerMap toOwnerMapDTO(
            Map map,
            long markerCount,
            long participantCount,
            boolean joined,
            MapJoinRequestStatus requestStatus,
            LocalDateTime requestRetryAvailableAt
    ) {
        return MapResponseDTO.OwnerMap.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                // 남의 지도 목록에서는 설명을 빼 달라는 요청 (#221). 필드는 구버전 앱 호환을 위해 남기고 값만 null
                .description(null)
                .markerCount(markerCount)
                .participantCount(participantCount)
                .groupCategory(map.getGroup_category())
                .placeCategory(map.getLocation_category())
                .createdAt(map.getCreatedAt() == null
                        ? null
                        : map.getCreatedAt().format(DateTimeFormatter.ofPattern("yyyy.MM.dd")))
                .joined(joined)
                .requestStatus(requestStatus)
                // 이 목록에는 소유자가 찾기를 켠 지도만 나오므로 사진 주소를 준다 (#221). #209~#221 사이에는 null이었다.
                .thumbnailUrl(map.getThumbnailUrl())
                .requestRetryAvailableAt(requestRetryAvailableAt)
                .build();
    }

    /**
     * 지도 찾기 허용 켜기·끄기 응답 DTO (#221)
     */
    public static MapResponseDTO.Discoverable toDiscoverableDTO(Map map) {
        return MapResponseDTO.Discoverable.builder()
                .mapId(map.getId())
                .discoverable(map.isDiscoverable())
                .build();
    }

    /**
     * 지도 대표 사진 올리기·지우기 응답 DTO (#197)
     */
    public static MapResponseDTO.Thumbnail toThumbnailDTO(Map map) {
        return MapResponseDTO.Thumbnail.builder()
                .mapId(map.getId())
                .thumbnailUrl(map.getThumbnailUrl())
                .build();
    }

    /**
     * 특정 소유자의 지도 목록 응답 DTO (#136)
     */
    public static MapResponseDTO.OwnerMaps toOwnerMapsDTO(User owner, List<MapResponseDTO.OwnerMap> maps) {
        return MapResponseDTO.OwnerMaps.builder()
                .ownerId(owner.getId())
                .nickname(owner.getNickname())
                .profileImage(UserConverter.toProfileImageInfo(owner))
                .maps(maps)
                .build();
    }

    /**
     * 받은 대기 중 초대 한 건 DTO (#177). 지도·보낸 사람은 JOIN FETCH로 이미 읽혀 있어야 한다.
     * 받은 시각은 마지막 변경 시각(updatedAt, 다시 초대 반영 #223), 비어 있으면 생성 시각. 목록 정렬 기준과 같다.
     */
    public static MapResponseDTO.ReceivedInvitation toReceivedInvitationDTO(
            MapInvitation invitation,
            long markerCount,
            long participantCount
    ) {
        Map map = invitation.getMap();
        User sender = invitation.getSender();
        return MapResponseDTO.ReceivedInvitation.builder()
                .mapInvitationId(invitation.getId())
                .mapId(map.getId())
                .title(map.getTitle())
                .description(map.getDescription())
                .markerCount(markerCount)
                .participantCount(participantCount)
                .inviterId(sender.getId())
                .inviterNickname(sender.getNickname())
                .inviterProfileImage(UserConverter.toProfileImageInfo(sender))
                .invitedAt(invitation.getUpdatedAt() != null ? invitation.getUpdatedAt() : invitation.getCreatedAt())
                .build();
    }

    public static MapResponseDTO.ReceivedInvitations toReceivedInvitationsDTO(List<MapResponseDTO.ReceivedInvitation> invitations) {
        return MapResponseDTO.ReceivedInvitations.builder()
                .invitations(invitations)
                .build();
    }

    /**
     * 받은 참여 요청 한 건 DTO (#198). 지도·요청자는 JOIN FETCH로 이미 읽혀 있어야 한다.
     * 요청 시각은 마지막 변경 시각(updatedAt, 되살림 반영), 비어 있으면 생성 시각.
     */
    public static MapResponseDTO.ReceivedJoinRequest toReceivedJoinRequestDTO(MapInvitation joinRequest) {
        Map map = joinRequest.getMap();
        User requester = joinRequest.getSender();
        return MapResponseDTO.ReceivedJoinRequest.builder()
                .mapInvitationId(joinRequest.getId())
                .mapId(map.getId())
                .title(map.getTitle())
                .requesterId(requester.getId())
                .requesterNickname(requester.getNickname())
                .requesterProfileImage(UserConverter.toProfileImageInfo(requester))
                .requestedAt(joinRequest.getUpdatedAt() != null ? joinRequest.getUpdatedAt() : joinRequest.getCreatedAt())
                .build();
    }

    public static MapResponseDTO.ReceivedJoinRequests toReceivedJoinRequestsDTO(List<MapResponseDTO.ReceivedJoinRequest> joinRequests) {
        return MapResponseDTO.ReceivedJoinRequests.builder()
                .joinRequests(joinRequests)
                .build();
    }
}
