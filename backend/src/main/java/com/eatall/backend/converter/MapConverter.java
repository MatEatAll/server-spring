package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import java.util.List;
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
        User user = mapParticipation.getUser();
        return MapResponseDTO.SearchMember.builder()
                .userId(user.getId())
                .nickname(user.getNickname())
                .profileImage(user.getProfileImage())
                .build();
    }

    /**
     * 지도 참여 멤버 전체 정보 DTO 변환
     */
    public static MapResponseDTO.SearchMembers toSearchMembersDTO(Long mapId, List<MapParticipation> mapParticipations) {
        List<MapResponseDTO.SearchMember> members = mapParticipations.stream()
                .map(MapConverter::toSearchMemberDTO)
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
                .profileImage(mapParticipation.getUser().getProfileImage())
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
                .profileImage(user.getProfileImage())
                .build();
    }

    /**
     * 지도 목록 조회 응답 DTO
     * */
    public static MapResponseDTO.SearchMap toMapListDTO(Map map, String nickname, String profileImage){
        return MapResponseDTO.SearchMap.builder()
                .mapId(map.getId())
                .title(map.getTitle())
                .description(map.getDescription())
                .nickname(nickname)
                .profileImage(profileImage)
                .build();
    }

    /**
     * 사용자 참여 지도 전체 목록 응답 DTO로 변환
     */
    public static MapResponseDTO.SearchMaps toSearchMapListDTO(List<MapParticipation> mapParticipations) {
        List<MapResponseDTO.SearchMap> mapsDto =  mapParticipations.stream()
                .map(participation -> {
                    Map map = participation.getMap();
                    User user = participation.getUser();
                    String nickname = user.getNickname();
                    String profileImage = user.getProfileImage();

                    return MapConverter.toMapListDTO(map, nickname, profileImage);
                })
                .collect(Collectors.toList());

        return MapResponseDTO.SearchMaps
                .builder()
                .maps(mapsDto)
                .build();
    }
}
