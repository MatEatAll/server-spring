package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.service.MapInviteLinkService;
import com.eatall.backend.service.MapMemberBanService;
import com.eatall.backend.service.MapService;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "Map", description = "지도 생성, 초대, 멤버 관리 등 지도 관련 API")
@Slf4j
@RestController
@RequestMapping("/api/map")
@RequiredArgsConstructor
public class MapController {
    private final MapService mapService;
    private final MapInviteLinkService mapInviteLinkService;
    private final MapMemberBanService mapMemberBanService;

    @Operation(
            summary = "지도 생성",
            description = "지도 제목, 설명, 카테고리 및 기본 권한으로 새로운 지도를 생성합니다."
    )
    @PostMapping
    public ApiResponse<MapResponseDTO.Create> createMap(@Valid @RequestBody MapRequestDTO.Create requestDto) {
        return ApiResponse.onSuccess(mapService.createMap(requestDto));
    }

    @Operation(
            summary = "지도 삭제",
            description = "지도를 삭제합니다. 지도 대표 사진 파일도 함께 지워집니다 (#197)."
    )
    @DeleteMapping("/{mapId}")
    public ApiResponse<SuccessStatus> deleteMap(@PathVariable Long mapId) {
        mapService.deleteMap(mapId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "지도 제목 수정",
            description = "지도의 제목을 수정합니다."
    )
    @PatchMapping("/{mapId}/title")
    public ApiResponse<MapResponseDTO.UpdateTitle> updateTitle(
            @RequestBody MapRequestDTO.UpdateTitle requestDto,
            @PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapService.updateTitle(requestDto, mapId));
    }

    @Operation(
            summary = "지도 설명 수정",
            description = "지도의 설명을 수정합니다."
    )
    @PatchMapping("/{mapId}/description")
    public ApiResponse<MapResponseDTO.UpdateDescription> updateDescription(
            @RequestBody MapRequestDTO.UpdateDescription requestDto,
            @PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapService.updateDescription(requestDto, mapId));
    }

    @Operation(
            summary = "지도 찾기 허용 켜기·끄기",
            description = "다른 사람이 이 지도를 찾을 수 있게 할지 정합니다 (#221). 본문 {\"discoverable\": true|false}. "
                    + "켠 지도만 남의 지도 목록(GET /api/map/owners/{ownerId}/maps)과 지도 소유자 찾기(GET /api/map/search)에 나오고 새 참여 요청을 받습니다. "
                    + "처음 값은 꺼짐(새 지도·기존 지도 모두). 끄더라도 이미 들어온 참여 요청은 그대로 남아 수락·거절·취소할 수 있습니다. "
                    + "지도 소유자(OWNER)만 할 수 있고(ALL·EDIT 권한 멤버도 불가) 같은 값으로 다시 보내도 성공합니다. 알림 없음. "
                    + "검사 순서: 비로그인 USER400-4(HTTP 401) → 지도 없음 MAP400-1 → 참여 안 함 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3. "
                    + "discoverable 값이 없으면 VALIDATION400-1. 실패는 USER400-4 외에는 HTTP 200 + isSuccess false. 응답 result: mapId, discoverable(바꾼 뒤 값)."
    )
    @PatchMapping("/{mapId}/discoverable")
    public ApiResponse<MapResponseDTO.Discoverable> updateDiscoverable(
            @PathVariable Long mapId,
            @Valid @RequestBody MapRequestDTO.UpdateDiscoverable requestDto) {
        return ApiResponse.onSuccess(mapService.updateDiscoverable(mapId, requestDto));
    }

    @Operation(
            summary = "지도 대표 사진 올리기·바꾸기",
            description = "지도 대표 사진 1장을 올리거나 바꿉니다 (#197). multipart/form-data 파트 image(파일 1개). "
                    + "지도 소유자(OWNER)만 할 수 있습니다(ALL·EDIT 권한 멤버도 불가). "
                    + "검사 순서: 비로그인 USER400-4(HTTP 401) → 지도 없음 MAP400-1 → 참여 안 함 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3 → "
                    + "파일 없음·빈 파일 FILE400-3 → 확장자 없음 FILE400-6 → 허용 형식(jpg·jpeg·png·gif·webp, 확장자 소문자) 아님 FILE400-5. "
                    + "한 장 최대 10MB, 넘으면 HTTP 413 + FILE400-9. 실패는 위 예외 외에 HTTP 200 + isSuccess false. "
                    + "응답 thumbnailUrl은 리뷰 사진과 같은 주소(GET /api/reviews/images/{filename})이고 로그인 토큰을 붙여 엽니다. "
                    + "바꾸면 옛 사진 파일은 지워져 옛 주소는 열리지 않습니다."
    )
    @PutMapping(value = "/{mapId}/thumbnail", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ApiResponse<MapResponseDTO.Thumbnail> updateThumbnail(
            @PathVariable Long mapId,
            @RequestPart(value = "image", required = false) MultipartFile image) {
        return ApiResponse.onSuccess(mapService.updateThumbnail(mapId, image));
    }

    @Operation(
            summary = "지도 대표 사진 지우기",
            description = "지도 대표 사진을 지웁니다 (#197). 지도 소유자(OWNER)만 할 수 있고 오류 코드는 올리기와 같습니다(MAP400-1, MAP_PARTICIPANT400-1, MAP400-3). "
                    + "사진이 원래 없어도 성공합니다. 응답 thumbnailUrl은 null이고, 옛 사진 파일은 지워집니다."
    )
    @DeleteMapping("/{mapId}/thumbnail")
    public ApiResponse<MapResponseDTO.Thumbnail> deleteThumbnail(@PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapService.deleteThumbnail(mapId));
    }

    @Operation(
            summary = "사용자 초대",
            description = "해당 지도에 사용자를 초대합니다. "
                    + "받는 사람 중 나(소유자)를 차단한 사람이 있으면 MAP_INVITATION400-6이고 아무도 초대되지 않습니다(전체 롤백, #204)."
    )
    @PostMapping("/{mapId}/invitation")
    public ApiResponse<MapResponseDTO.InviteUsers> inviteUsers(
            @RequestBody MapRequestDTO.Invite requestDto,
            @PathVariable Long mapId){

        return ApiResponse.onSuccess(mapService.inviteUsers(requestDto, mapId));
    }

    @Operation(
            summary = "초대 수락",
            description = "지도 초대를 수락합니다. 소유자가 받은 참여 요청(POST /{mapId}/share)을 수락할 때도 씁니다(요청자가 참여하고 요청자에게 MAP_JOIN_ACCEPTED 알림). "
                    + "수락하면 반대 방향의 대기 중 초대·참여 요청도 ACCEPTED로 닫힙니다. 이미 처리된 기록 MAP_INVITATION400-2, 받은 기록이 없거나 취소됨 MAP_INVITATION400-1. "
                    + "강퇴된 사람이 다시 수락으로 들어오면 강퇴 기록이 지워져 그 뒤로는 초대 링크로도 참여할 수 있습니다 (#201). "
                    + "내가 차단한 사람이 보낸 초대·참여 요청은 수락할 수 없습니다 MAP_INVITATION400-6(차단할 때 대기 기록이 거절로 닫히므로 보통은 생기지 않음, #204)."
    )
    @GetMapping("/{mapInvitationId}/accept")
    public ApiResponse<SuccessStatus> acceptInvitation(
            @PathVariable Long mapInvitationId){

        mapMemberBanService.acceptInvitation(mapInvitationId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "초대 거절",
            description = "지도 초대를 거절합니다. 소유자가 받은 참여 요청을 거절할 때도 씁니다(알림 없음, 요청자는 24시간 뒤 다시 요청 가능)."
    )
    @GetMapping("/{mapInvitationId}/reject")
    public ApiResponse<SuccessStatus> rejectInvitation(
            @PathVariable Long mapInvitationId){

        mapService.rejectInvitation(mapInvitationId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "참여자 조회",
            description = "지도의 참여자 목록을 조회합니다. "
                    + "내가 차단한 멤버는 nickname '차단한 사용자', profileImage null로 가려서 주고 blockedByMe true입니다(userId·authority는 그대로, 멤버는 그대로 유지). "
                    + "그 밖의 항목은 blockedByMe false (#204)."
    )
    @GetMapping("/{mapId}/members")
    public ApiResponse<MapResponseDTO.SearchMembers> searchMembers(
            @PathVariable Long mapId){
        return ApiResponse.onSuccess(mapService.searchMembers(mapId));
    }

    @Operation(
            summary = "참여자 제거",
            description = "지도의 참여자를 제거합니다. 지도 관리자(OWNER)만 요청할 수 있으며, 관리자가 아니면 MAP400-3을 반환합니다. "
                    + "제거된 사람은 강퇴 기록이 남아 초대 링크로는 다시 참여할 수 없습니다(MAP_INVITE_LINK400-4). "
                    + "소유자의 직접 초대·참여 요청 수락으로는 다시 들어올 수 있고, 그때 강퇴 기록이 지워집니다 (#201)."
    )
    @DeleteMapping("/{mapId}/members")
    public ApiResponse<MapResponseDTO.RemoveMembers> removeMembers(
            @PathVariable Long mapId,
            @RequestBody MapRequestDTO.RemoveMembers requestDto) {
        return ApiResponse.onSuccess(mapMemberBanService.removeMembers(mapId, requestDto));
    }

    @Operation(
            summary = "참여자 권한 수정",
            description = "지도의 참여자 권한을 수정합니다. 지도 관리자(OWNER)만 요청할 수 있으며, 관리자가 아니면 MAP400-3을 반환합니다."
    )
    @PatchMapping("/{mapId}/members/authority")
    public ApiResponse<?> updateMembersAuthority(
            @PathVariable Long mapId,
            @RequestBody MapRequestDTO.UpdateAuthority requestDto) {
        mapService.updateMembersAuthority(mapId, requestDto);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "지도 소유자 검색",
            description = "닉네임으로 지도 소유자를 검색합니다(로그인 없이 가능). "
                    + "찾기를 켠 지도(discoverable true)를 소유한 사람만 나옵니다(멤버로만 참여한 사람·꺼진 지도만 가진 사람은 안 나옴, #221). "
                    + "닉네임 일부만 맞아도 찾습니다(앞뒤 공백 무시, %·_ 는 보통 글자). 순서: 같은 닉네임 → 그 글자로 시작하는 닉네임 → 나머지, 같은 단계 안은 닉네임 순. 최대 20명. "
                    + "로그인해서 부르면 나 자신은 빠집니다. nickname이 없거나 빈 값·공백뿐이면 빈 목록입니다. 결과가 없어도 빈 목록(오류 아님). 차단 관계로는 거르지 않습니다."
    )
    @GetMapping("/search")
    public ApiResponse<MapResponseDTO.SearchOwners> searchMapOwner(
            @RequestParam(required = false) String nickname){
        return ApiResponse.onSuccess(mapService.searchMapOwners(nickname));
    }

    @Operation(
            summary = "특정 소유자의 지도 목록 조회",
            description = "ownerId 사용자가 소유(OWNER)하고 찾기를 켠(discoverable true) 지도 목록을 최신 생성 순으로 조회합니다 (#221). "
                    + "꺼진 지도는 나오지 않습니다(본인 ownerId로 조회해도 같음, 본인 전체 목록은 GET /api/map). 로그인한 사용자만 호출할 수 있습니다(비로그인 USER400-4). "
                    + "각 지도에 조회자의 참여 여부(joined)와 조회자가 보낸 참여 요청 상태(requestStatus: NONE/PENDING/ACCEPTED/DECLINED)를 함께 돌려줍니다. "
                    + "거절된 지 24시간 안이면 requestStatus DECLINED와 다시 요청할 수 있는 시각 requestRetryAvailableAt(거절 시각 + 24시간, 시간대 없는 서버 시각), "
                    + "24시간이 지나면 requestStatus NONE(다시 요청 가능)과 requestRetryAvailableAt null입니다. 그 밖의 상태는 requestRetryAvailableAt null (#221). "
                    + "없는 사용자는 USER400-1, 켠 지도가 없으면 빈 목록입니다. "
                    + "description은 항상 null입니다(필드 유지). thumbnailUrl은 지도 사진 주소(없으면 null)입니다 (#221. #209~#221 사이에는 항상 null)."
    )
    @GetMapping("/owners/{ownerId}/maps")
    public ApiResponse<MapResponseDTO.OwnerMaps> searchOwnerMaps(
            @PathVariable Long ownerId){
        return ApiResponse.onSuccess(mapService.searchOwnerMaps(ownerId));
    }

    @Operation(
            summary = "받은 지도 초대 목록 조회",
            description = "로그인한 사용자가 받은 대기 중(PENDING) 지도 초대를 받은 시각 최신순으로 조회합니다(비로그인 USER400-4). "
                    + "이미 참여 중인 지도의 것(지도 소유자로서 받은 참여 요청 포함)은 빠집니다. 없으면 빈 목록입니다. "
                    + "거절·강퇴 뒤 다시 초대받은 초대는 초대 번호는 그대로이고, invitedAt과 정렬은 다시 초대받은 시각 기준입니다. "
                    + "title은 지도 이름이고, mapInvitationId로 수락(/{mapInvitationId}/accept)·거절(/{mapInvitationId}/reject)합니다."
    )
    @GetMapping("/invitations/received")
    public ApiResponse<MapResponseDTO.ReceivedInvitations> searchReceivedInvitations(){
        return ApiResponse.onSuccess(mapService.searchReceivedInvitations());
    }

    @Operation(
            summary = "유저의 지도 목록 조회",
            description = "유저가 소유하거나 참여 중인 지도 목록을 조회합니다. "
                    + "각 지도의 nickname·profileImage는 지도 소유자 정보입니다(내가 만든 지도면 내 정보, host로 구분). "
                    + "소유자가 없는 지도(탈퇴 등)는 nickname '존재하지 않는 회원입니다', profileImage null. "
                    + "thumbnailUrl은 지도 대표 사진 주소이고 없으면 null입니다 (#197). "
                    + "내가 차단한 사람이 소유자인 지도는 nickname '차단한 사용자', profileImage null입니다 (#204). "
                    + "discoverable은 지도 찾기 허용 값입니다(처음 false, 소유자가 PATCH /api/map/{mapId}/discoverable로 바꿈, #221)."
    )
    @GetMapping
    public ApiResponse<MapResponseDTO.SearchMaps> searchMapList(){
        return ApiResponse.onSuccess(mapService.searchMapList());
    }

    @Operation(
            summary = "지도 참여 요청",
            description = "지도 소유자에게 이 지도에 참여하고 싶다고 요청합니다(소유자에게 MAP_JOIN_REQUEST 알림). "
                    + "자기 지도 MAP_INVITATION400-4, 이미 참여 중 MAP_PARTICIPANT400-2, "
                    + "찾기 허용이 꺼진 지도 MAP_INVITATION400-7(#221, 차단·대기 검사보다 먼저. 이미 들어온 요청은 그대로), "
                    + "대기 중 요청 있음 MAP_INVITATION400-3, "
                    + "지도 소유자가 나를 차단함 MAP_INVITATION400-6(#204, 대기·24시간 검사보다 먼저), "
                    + "거절된 지 24시간 안 MAP_INVITATION400-5. 거절 24시간 뒤·강퇴 뒤에는 같은 요청 번호로 다시 요청됩니다."
    )
    @PostMapping("/{mapId}/share")
    public ApiResponse<SuccessStatus> requestMapShare(
            @PathVariable Long mapId){
        mapService.requestMapShare(mapId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "지도 참여 요청 취소",
            description = "내가 이 지도 소유자에게 보낸 대기 중 참여 요청을 취소합니다(기록 삭제, 알림 없음, 바로 다시 요청 가능). "
                    + "보낸 요청이 없으면 MAP_INVITATION400-1, 이미 수락·거절된 요청은 MAP_INVITATION400-2, 지도 없음 MAP400-1."
    )
    @DeleteMapping("/{mapId}/share")
    public ApiResponse<SuccessStatus> cancelJoinRequest(
            @PathVariable Long mapId){
        mapService.cancelJoinRequest(mapId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(
            summary = "받은 지도 참여 요청 목록 조회",
            description = "로그인한 사용자가 소유자(OWNER)인 지도에 온 대기 중(PENDING) 참여 요청을 요청 시각 최신순으로 조회합니다(비로그인 USER400-4). "
                    + "요청자가 이미 참여 중인 것은 빠집니다. 없으면 빈 목록입니다. 받은 초대 목록과 겹치지 않습니다. "
                    + "title은 지도 이름이고, mapInvitationId로 수락(/{mapInvitationId}/accept)·거절(/{mapInvitationId}/reject)합니다."
    )
    @GetMapping("/join-requests/received")
    public ApiResponse<MapResponseDTO.ReceivedJoinRequests> searchReceivedJoinRequests(){
        return ApiResponse.onSuccess(mapService.searchReceivedJoinRequests());
    }

    // ===== #201 링크로 지도 초대 =====

    @Operation(
            summary = "지도 초대 링크 만들기",
            description = "지도 초대 링크를 만듭니다 (#201). 지도 소유자(OWNER)만 할 수 있습니다. 요청 본문 없음. "
                    + "지금 쓸 수 있는 링크가 있으면 새로 만들지 않고 그 링크를 그대로 돌려줍니다(끝나는 시각도 그대로, 늘어나지 않음). "
                    + "링크를 끈 뒤나 만료된 뒤에 부르면 새 링크(새 token)를 만듭니다. 유효 기간은 만든 때부터 7일(서버 설정 값). "
                    + "token은 43자 무작위 값이고 지도 번호를 담지 않습니다. inviteUrl = 서버 설정 주소(기본 https://mateatall.com/invite/) + token. "
                    + "검사 순서: 비로그인 USER400-4(HTTP 401) → 지도 없음 MAP400-1 → 참여 안 함 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3. "
                    + "실패는 USER400-4 외에는 HTTP 200 + isSuccess false."
    )
    @PostMapping("/{mapId}/invite-link")
    public ApiResponse<MapResponseDTO.InviteLink> createInviteLink(@PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapInviteLinkService.createInviteLink(mapId));
    }

    @Operation(
            summary = "지금 쓸 수 있는 지도 초대 링크 조회",
            description = "지도 소유자(OWNER)가 지금 쓸 수 있는 초대 링크와 끝나는 시각을 봅니다 (#201). "
                    + "쓸 수 있는 링크가 없으면(만든 적 없음·끔·만료) 오류가 아니라 active false이고 token·inviteUrl·expiresAt·createdAt은 null입니다. "
                    + "오류 코드는 만들기와 같습니다(USER400-4, MAP400-1, MAP_PARTICIPANT400-1, MAP400-3)."
    )
    @GetMapping("/{mapId}/invite-link")
    public ApiResponse<MapResponseDTO.InviteLink> getActiveInviteLink(@PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapInviteLinkService.getActiveInviteLink(mapId));
    }

    @Operation(
            summary = "지도 초대 링크 끄기",
            description = "지도 소유자(OWNER)가 지금 쓸 수 있는 초대 링크를 끕니다 (#201). 끈 링크로는 정보 조회·참여가 안 됩니다(MAP_INVITE_LINK400-3). "
                    + "쓸 수 있는 링크가 없어도 성공합니다. 응답은 active false. 끈 뒤 만들기를 부르면 새 링크가 생깁니다. "
                    + "오류 코드는 만들기와 같습니다(USER400-4, MAP400-1, MAP_PARTICIPANT400-1, MAP400-3)."
    )
    @DeleteMapping("/{mapId}/invite-link")
    public ApiResponse<MapResponseDTO.InviteLink> disableInviteLink(@PathVariable Long mapId) {
        return ApiResponse.onSuccess(mapInviteLinkService.disableInviteLink(mapId));
    }

    @Operation(
            summary = "초대 링크로 지도 정보 조회 (로그인 없이 가능)",
            description = "초대 링크 token으로 지도 이름·설명, 소유자 닉네임·프로필 이미지, 마커 수, 멤버 수(소유자 포함), 링크 끝나는 시각을 봅니다 (#201). "
                    + "로그인 토큰 없이 부를 수 있고, 로그인해서 불러도 같은 응답입니다(토큰을 붙이면 만료·잘못된 토큰은 HTTP 401 TOKEN401-x). "
                    + "지도 번호·지도 사진 주소·소유자 id·멤버 목록은 주지 않습니다. "
                    + "없는 링크 MAP_INVITE_LINK400-1, 꺼진 링크 MAP_INVITE_LINK400-3, 만료된 링크 MAP_INVITE_LINK400-2(꺼짐을 먼저 봄). "
                    + "이 세 경우 result가 없습니다(지도 정보 없음). 실패는 HTTP 200 + isSuccess false."
    )
    @GetMapping("/invite-links/{token}")
    public ApiResponse<MapResponseDTO.InviteLinkInfo> getInviteLinkInfo(@PathVariable String token) {
        return ApiResponse.onSuccess(mapInviteLinkService.getInviteLinkInfo(token));
    }

    @Operation(
            summary = "초대 링크로 지도 참여",
            description = "로그인한 사용자가 초대 링크로 지도에 참여합니다 (#201). 요청 본문 없음. 역할은 MEMBER, 권한은 지도 기본 권한(default_authority)입니다. "
                    + "성공 result: mapId, authority. "
                    + "검사 순서: 비로그인 USER400-4(HTTP 401) → 없는 사용자 USER400-1 → 없는 링크 MAP_INVITE_LINK400-1 → 꺼진 링크 MAP_INVITE_LINK400-3 → "
                    + "만료된 링크 MAP_INVITE_LINK400-2 → 이미 참여 중(소유자 포함) MAP_PARTICIPANT400-2, 이때만 실패 응답에 result.mapId가 있습니다 → "
                    + "이 지도에서 강퇴된 사람 MAP_INVITE_LINK400-4(소유자 직접 초대 수락·참여 요청으로는 다시 들어올 수 있음) → "
                    + "지도 소유자가 나를 차단함 MAP_INVITE_LINK400-4(#204, 강퇴와 같은 코드. 이때는 참여 요청도 MAP_INVITATION400-6으로 막힘). "
                    + "참여하면 그 사람과 소유자 사이의 대기 중 초대·참여 요청은 ACCEPTED로 닫혀 받은 목록에서 빠집니다. 소유자에게 알림은 보내지 않습니다. "
                    + "실패는 USER400-4 외에는 HTTP 200 + isSuccess false."
    )
    @PostMapping("/invite-links/{token}/join")
    public ApiResponse<MapResponseDTO.InviteLinkJoin> joinByInviteLink(@PathVariable String token) {
        return ApiResponse.onSuccess(mapInviteLinkService.joinByInviteLink(token));
    }
}
