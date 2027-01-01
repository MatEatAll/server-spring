package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.*;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.MapConverter;
import com.eatall.backend.converter.UserConverter;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapJoinRequestStatus;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.*;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MapService {
    private final UserRepository userRepository;
    private final MapRepository mapRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final MapInvitationRepository mapInvitationRepository;
    private final FcmService fcmService;
    private final FileService fileService;

    public MapResponseDTO.Create createMap(MapRequestDTO.Create requestDto){
        User user = getAuthenticatedUser();

        Map map = Map.builder()
                .title(requestDto.getTitle())
                .description(requestDto.getDescription())
                .group_category(requestDto.getGroupCategory())
                .location_category(requestDto.getPlaceCategory())
                .default_authority(requestDto.getDefaultAuthority())
                .build();

        MapParticipation mapParticipation = MapParticipation.builder()
                .map(map)
                .user(user)
                .authority(MapAuthority.ALL)
                .role(MapRole.OWNER)
                .build();

        map.getParticipations().add(mapParticipation);

        mapRepository.save(map);

        log.debug("[MapService - createMap] 지도(ID: {})를 생성하고 소유자(ID: {})로 설정", map.getId(), user.getId());

        return MapConverter.toCreateDTO(map,user);
    }

    public void deleteMap(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        MapParticipation mapParticipation = validateParticipation(mapId, userId);

        if (mapParticipation.getRole() != MapRole.OWNER) {
            throw new MapParticipationExceptionHandler(ErrorStatus.MAP_NOT_OWNER);
        }

        removeMap(mapParticipation.getMap());
    }

    /**
     * 지도 삭제 본체(권한 검사 없음). 지도 삭제 API(deleteMap)와 회원 탈퇴의 '혼자 쓰던 지도' 삭제(#227)가 같이 쓴다.
     * 참여·초대·마커(지운 마커 포함)·리뷰(사진·태그 행)는 엔티티 cascade, 초대 링크·강퇴 기록은 외래 키 cascade로 함께 지워진다.
     * 리뷰 사진 파일은 지우지 않는다(기존 지도 삭제와 같은 한계).
     */
    public void removeMap(Map map) {
        Long mapId = map.getId();
        String thumbnailUrl = map.getThumbnailUrl();

        mapRepository.delete(map);

        // 대표 사진 파일은 지도 삭제가 커밋된 뒤에 지운다. 롤백되면 남긴다 (#197)
        deleteThumbnailFilesAfterTransaction(mapId, thumbnailUrl, null);
    }

    /**
     * 지도 대표 사진 올리기·바꾸기 (#197)
     * 지도 소유자(OWNER)만 할 수 있다. 검사 순서: 지도 없음 MAP400-1 → 비참여 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3 → 파일 없음 FILE400-3.
     * 파일은 검사를 모두 통과한 뒤에 저장하고(남의 지도에 파일이 쌓이지 않게), 옛 파일은 커밋 뒤에 지운다(롤백되면 새 파일을 지운다).
     */
    public MapResponseDTO.Thumbnail updateThumbnail(Long mapId, MultipartFile image) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        Map map = validateOwner(mapId, userId).getMap();

        if (image == null || image.isEmpty()) {
            throw new FileExceptionHandler(ErrorStatus.EMPTY_FILE);
        }

        String newUrl = fileService.saveMapThumbnail(image);
        String oldUrl = map.getThumbnailUrl();
        map.updateThumbnailUrl(newUrl);

        deleteThumbnailFilesAfterTransaction(mapId, oldUrl, newUrl);

        log.debug("[MapService - updateThumbnail] 사용자(ID: {})가 지도(ID: {}) 대표 사진 변경 (옛 사진 있음: {})", userId, mapId, oldUrl != null);
        return MapConverter.toThumbnailDTO(map);
    }

    /**
     * 지도 대표 사진 지우기 (#197). 소유자만, 사진이 없어도 성공(멱등). 파일은 커밋 뒤에 지운다.
     */
    public MapResponseDTO.Thumbnail deleteThumbnail(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        Map map = validateOwner(mapId, userId).getMap();

        String oldUrl = map.getThumbnailUrl();
        if (oldUrl != null) {
            map.updateThumbnailUrl(null);
            deleteThumbnailFilesAfterTransaction(mapId, oldUrl, null);
        }

        log.debug("[MapService - deleteThumbnail] 사용자(ID: {})가 지도(ID: {}) 대표 사진 삭제 (사진 있었음: {})", userId, mapId, oldUrl != null);
        return MapConverter.toThumbnailDTO(map);
    }

    /** 관리자 신고 처리(#204 지도 REMOVE)로 가린 지도의 제목 */
    public static final String MODERATED_MAP_TITLE = "운영 정책에 따라 가려진 지도";

    /**
     * 관리자 신고 처리(#204, 안 M1 지도 REMOVE): 지도를 지우지 않고 가린다.
     * 제목은 MODERATED_MAP_TITLE, 설명은 빈 값, 대표 사진은 비우고 파일은 커밋 뒤 지운다. 멤버·마커·리뷰는 그대로.
     * 권한 검사 없음(관리자 확인은 부르는 쪽 AdminReportService). 소유자는 나중에 제목을 다시 바꿀 수 있다.
     */
    public void hideMapByModerator(Map map) {
        map.setTitle(MODERATED_MAP_TITLE);
        map.setDescription("");
        clearThumbnailByModerator(map);
        log.info("[MapService - hideMapByModerator] 지도(ID: {})를 신고 처리로 가림", map.getId());
    }

    /**
     * 관리자 신고 처리(#204 지도 REMOVE_PICTURES): 대표 사진만 비우고 파일은 커밋 뒤 지운다(deleteThumbnail과 같은 방식).
     * @return 지운 사진이 있었으면 true
     */
    public boolean clearThumbnailByModerator(Map map) {
        String oldUrl = map.getThumbnailUrl();
        if (oldUrl == null) {
            return false;
        }
        map.updateThumbnailUrl(null);
        deleteThumbnailFilesAfterTransaction(map.getId(), oldUrl, null);
        return true;
    }

    /**
     * 커밋되면 onCommit 파일을, 롤백되면 onRollback 파일을 지운다(리뷰 수정 #135와 같은 방식).
     * 트랜잭션 동기화가 없으면(단위 테스트 등) 바로 onCommit 파일을 지운다.
     */
    private void deleteThumbnailFilesAfterTransaction(Long mapId, String onCommit, String onRollback) {
        if (onCommit == null && onRollback == null) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteThumbnailFile(mapId, onCommit);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deleteThumbnailFile(mapId, onCommit);
                } else if (status == STATUS_ROLLED_BACK) {
                    deleteThumbnailFile(mapId, onRollback);
                }
            }
        });
    }

    /**
     * 지도 대표 사진 파일 하나를 지운다. 실패해도 요청은 성공으로 두고 WARN 로그만 남긴다(디스크에 고아 파일만 남음).
     * 서버가 저장한 지도 사진(파일명 map_ 접두어)만 지워, 다른 주소가 들어 있어도 리뷰 사진을 지우지 않는다.
     */
    private void deleteThumbnailFile(Long mapId, String url) {
        if (url == null) {
            return;
        }
        String fileName = url.substring(url.lastIndexOf('/') + 1);
        if (!fileName.startsWith(FileService.MAP_THUMBNAIL_FILE_PREFIX)) {
            log.warn("[MapService] 지도 사진 파일이 아니어서 지우지 않음 mapId={}, file={}", mapId, fileName);
            return;
        }
        boolean deleted;
        try {
            deleted = fileService.deleteFile(url);
        } catch (RuntimeException e) {
            deleted = false;
        }
        if (!deleted) {
            log.warn("[MapService] 지도 썸네일 파일 삭제 실패 mapId={}, file={}", mapId, fileName);
        }
    }

    public MapResponseDTO.UpdateTitle updateTitle(MapRequestDTO.UpdateTitle requestDto, Long mapId){
        User user = getAuthenticatedUser();

        MapParticipation participation = validateParticipation(mapId, user.getId());
        validateAuthority(participation.getAuthority(), MapAuthority.ALL, MapAuthority.EDIT);
        participation.getMap().setTitle(requestDto.getTitle());

        log.debug("[MapService - updateTitle] 지도(ID: {}) 제목을 '{}'로 변경", mapId, requestDto.getTitle());
        return MapConverter.toUpdateTitleDTO(participation.getMap());
    }

    public MapResponseDTO.UpdateDescription updateDescription(MapRequestDTO.UpdateDescription requestDto, Long mapId){
        User user = getAuthenticatedUser();
        MapParticipation participation = validateParticipation(mapId, user.getId());

        validateAuthority(participation.getAuthority(), MapAuthority.ALL, MapAuthority.EDIT);

        participation.getMap().setDescription(requestDto.getDescription());

        log.debug("[MapService - updateDescription] 지도(ID: {}) 설명을 '{}'로 변경", mapId, requestDto.getDescription());
        return MapConverter.toUpdateDescriptionDTO(participation.getMap());
    }

    /**
     * 지도 찾기 허용 켜기·끄기 (#221). 지도 소유자(OWNER)만, 같은 값으로 다시 불러도 성공. 알림 없음.
     * 검사 순서: 지도 없음 MAP400-1 → 참여 안 함 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3.
     * 끌 때 이미 들어온 참여 요청(map_invitation)은 건드리지 않는다.
     */
    public MapResponseDTO.Discoverable updateDiscoverable(Long mapId, MapRequestDTO.UpdateDiscoverable requestDto) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        Map map = validateOwner(mapId, userId).getMap();

        boolean before = map.isDiscoverable();
        map.updateDiscoverable(requestDto.getDiscoverable());

        log.info("[MapService - updateDiscoverable] 사용자(ID: {})가 지도(ID: {}) 찾기 허용 {} -> {}", userId, mapId, before, map.isDiscoverable());
        return MapConverter.toDiscoverableDTO(map);
    }

    public MapResponseDTO.InviteUsers inviteUsers(MapRequestDTO.Invite requestDto, Long mapId) {
        User sender = getAuthenticatedUser();
        Map map = getMapById(mapId);
        MapParticipation participation = validateParticipation(mapId, sender.getId());

        // 지도 관리자가 아닌 경우
        if(participation.getRole() != MapRole.OWNER){
            log.debug("[MapService - inviteUsers] 사용자(ID: {})는 지도(ID: {})의 소유자가 아님", sender.getId(), mapId);
            throw new MapExceptionHandler(ErrorStatus.MAP_NOT_OWNER);
        }

        List<MapInvitation> invitations = requestDto.getUserIds().stream()
                .map(receiverId -> {

                    User receiver = userRepository.findById(receiverId)
                            .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

                    // 초대 대상이 이미 지도에 참여 중인지 확인
                    if (mapParticipationRepository.existsByMapIdAndUserId(map.getId(), receiverId)) {
                        throw new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS);
                    }

                    // 초대받을 사람이 나(소유자)를 차단했으면 막는다 (#204). 한 명이라도 걸리면 전체 롤백(기존 규칙)
                    if (userRepository.isBlocking(receiverId, sender.getId())) {
                        log.info("[MapService - inviteUsers] 초대 대상(ID: {})이 소유자(ID: {})를 차단해 초대 거절", receiverId, sender.getId());
                        throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_BLOCKED);
                    }

                    // 같은 (지도, 보낸 사람, 받는 사람) 초대 기록이 있으면 (#181)
                    // - PENDING: 답을 기다리는 초대가 있으므로 막는다
                    // - ACCEPTED(뒤에 강퇴·탈퇴)·DECLINED: 유일 제약 때문에 새 행 대신 그 기록을 PENDING으로 되살린다
                    //   (지금 참여 중인 사람은 위에서 이미 막혔다)
                    Optional<MapInvitation> existing = mapInvitationRepository
                            .findByMapIdAndSenderIdAndReceiverId(map.getId(), sender.getId(), receiverId);
                    if (existing.isPresent()) {
                        MapInvitation invitation = existing.get();
                        if (invitation.getStatus() == InvitationStatus.PENDING) {
                            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_ALREADY_EXISTS);
                        }
                        log.debug("[MapService - inviteUsers] 초대(ID: {})를 {}에서 PENDING으로 되살림", invitation.getId(), invitation.getStatus());
                        invitation.updateStatus(InvitationStatus.PENDING);
                        return invitation;
                    }

                    return MapInvitation.builder()
                            .map(map)
                            .sender(sender)
                            .receiver(receiver)
                            .status(InvitationStatus.PENDING)
                            .build();
                })
                .collect(Collectors.toList());

        mapInvitationRepository.saveAll(invitations);

        invitations.forEach(invitation ->
                fcmService.sendToUser(
                        NotificationType.MAP_INVITATION,
                        invitation.getReceiver(),
                        invitation.getSender().getNickname(),
                        invitation.getMap().getTitle(),
                        invitation.getId(),
                        FcmService.extraData(
                                "inviterNickname", invitation.getSender().getNickname(),
                                "mapName", invitation.getMap().getTitle())
                ));

        log.debug("[MapService - inviteUsers] 사용자(ID: {})가 지도(ID: {})에 사용자 {}명 초대", sender.getId(), mapId, invitations.size());
        return MapConverter.toInviteDTO(invitations);
    }

    /**
     * 초대·참여 요청 수락 (#166)
     * - 초대(inviteUsers): 보낸 사람=지도 소유자, 받는 사람=초대받은 사람 → 받는 사람(초대받은 사람)이 수락하고 받는 사람이 참여자가 된다.
     * - 참여 요청(requestMapShare): 보낸 사람=요청자, 받는 사람=지도 소유자 → 받는 사람(소유자)이 수락하고 보낸 사람(요청자)이 참여자가 된다.
     * 수락은 받는 사람만 할 수 있다(그 외 사용자는 MAP_INVITATION_NOT_EXISTS).
     * 새 참여자의 권한은 지도의 기본 권한(default_authority)을 따른다.
     * 새로 만든 참여 행을 돌려준다(#201: 컨트롤러는 MapMemberBanService를 거쳐 불러 강퇴 기록을 지운다).
     */
    public MapParticipation acceptInvitation(Long mapInvitationId){
        User currentUser = getAuthenticatedUser();

        // 현재 로그인한 유저가 받은 초대·참여 요청인지 확인 (초대받은 사람 또는 참여 요청을 받은 지도 소유자)
        MapInvitation mapInvitation = mapInvitationRepository.findByIdAndReceiverId(mapInvitationId, currentUser.getId())
                .orElseThrow(() -> new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_NOT_EXISTS));

        // 이미 거절되었거나 수락된 초대인지 확인
        InvitationStatus status = mapInvitation.getStatus();
        if (status == InvitationStatus.ACCEPTED || status == InvitationStatus.DECLINED) {
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_ALREADY_PROCESSED);
        }

        // 내가 차단한 사람이 보낸 기록은 수락할 수 없다 (#204). 차단 때 대기 기록을 닫으므로 보통은 오지 않는 방어 검사
        if (userRepository.isBlocking(currentUser.getId(), mapInvitation.getSender().getId())) {
            log.info("[MapService - acceptInvitation] 사용자(ID: {})가 차단한 사용자(ID: {})의 기록(ID: {}) 수락 거절",
                    currentUser.getId(), mapInvitation.getSender().getId(), mapInvitation.getId());
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_BLOCKED);
        }

        Map map = mapInvitation.getMap();
        boolean joinRequest = isJoinRequest(mapInvitation);

        // 참여 요청이면 요청을 보낸 사람, 초대면 초대받은 사람이 새 참여자
        User newParticipant = joinRequest ? mapInvitation.getSender() : mapInvitation.getReceiver();

        // 이미 지도 참여 중인지 확인
        if (mapParticipationRepository.existsByMapIdAndUserId(map.getId(), newParticipant.getId())) {
            throw new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS);
        }

        mapInvitation.updateStatus(InvitationStatus.ACCEPTED);

        // 지도 참여 등록: 권한은 지도의 기본 권한을 따른다
        MapParticipation participation = MapParticipation.builder()
                .map(map)
                .user(newParticipant)
                .authority(defaultAuthorityOf(map))
                .role(MapRole.MEMBER) // 기본 참여자는 MEMBER
                .build();

        log.debug("[MapService - acceptInvitation] 사용자(ID: {})가 {}(ID: {})를 수락, 사용자(ID: {})가 지도(ID: {})에 참여",
                currentUser.getId(), joinRequest ? "참여 요청" : "초대", mapInvitation.getId(), newParticipant.getId(), map.getId());
        mapParticipationRepository.save(participation);

        // 반대 방향 대기 기록(초대 ↔ 참여 요청)을 닫고, 참여 요청 수락이면 요청자에게 알린다 (#198)
        closeOppositePendingRecord(mapInvitation);
        if (joinRequest) {
            notifyJoinRequestAccepted(mapInvitation, currentUser);
        }
        return participation;
    }

    /**
     * 참여 요청인지 판단한다. 참여 요청은 받는 사람이 지도 소유자(OWNER)이고,
     * 초대는 보낸 사람이 지도 소유자다(inviteUsers는 소유자만 호출 가능하고, 이미 참여 중인 사람은 초대할 수 없다).
     */
    private boolean isJoinRequest(MapInvitation mapInvitation) {
        return mapParticipationRepository.findByMapIdAndRole(mapInvitation.getMap().getId(), MapRole.OWNER)
                .map(owner -> owner.getUser().getId().equals(mapInvitation.getReceiver().getId()))
                .orElse(false);
    }

    // 초대·참여 요청 수락과 초대 링크 참여(#201)가 같은 규칙을 쓴다
    static MapAuthority defaultAuthorityOf(Map map) {
        MapAuthority defaultAuthority = map.getDefault_authority();
        if (defaultAuthority == null) {
            // default_authority는 NOT NULL 컬럼이라 정상 데이터에서는 오지 않는다. 방어적으로 가장 낮은 권한을 준다.
            log.warn("[MapService - defaultAuthorityOf] 지도(ID: {})의 기본 권한이 비어 있어 READ로 참여시킴", map.getId());
            return MapAuthority.READ;
        }
        return defaultAuthority;
    }

    public void rejectInvitation(Long mapInvitationId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        // 현재 로그인한 유저가 초대받은 내역이 있는지 확인
        MapInvitation mapInvitation = mapInvitationRepository.findByIdAndReceiverId(mapInvitationId, userId)
                .orElseThrow(() -> new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_NOT_EXISTS));

        // 이미 거절되었거나 수락된 초대인지 확인
        InvitationStatus status = mapInvitation.getStatus();
        if (status == InvitationStatus.ACCEPTED || status == InvitationStatus.DECLINED) {
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_ALREADY_PROCESSED);
        }

        // 상태를 거절로 업데이트
        mapInvitation.updateStatus(InvitationStatus.DECLINED);
    }

    @Transactional(readOnly = true)
    public MapResponseDTO.SearchMembers searchMembers(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        // 해당 지도가 존재하는지 확인
        mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));

        // 해당 지도의 참여자만 조회가 가능하도록
        if (!mapParticipationRepository.existsByMapIdAndUserId(mapId, userId)) {
            throw new MapExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS);
        }

        List<MapParticipation> mapParticipations = mapParticipationRepository.findAllByMapId(mapId);

        // 내가 차단한 멤버는 이름·사진을 가리고 blockedByMe=true (#204, 설계 B1+N1). 멤버 자체는 그대로 보여 준다
        Set<Long> blockedUserIds = new HashSet<>(userRepository.findBlockedUserIdsByBlockerId(userId));
        return MapConverter.toSearchMembersDTO(mapId, mapParticipations, blockedUserIds);
    }

    public void updateMembersAuthority(Long mapId, MapRequestDTO.UpdateAuthority requestDto){
        // 지도 관리자(OWNER)만 멤버 권한을 바꿀 수 있다 (#154)
        validateOwner(mapId, AuthenticationUtil.getAuthenticatedUserId());

        requestDto.getUserIds().forEach(memberId -> {
                    //존재하는 유저인지 확인
                    if(!userRepository.existsById(memberId)){
                        throw new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS);
                    }

                    // 지도 참여 여부 확인
                    MapParticipation mp = mapParticipationRepository.findByMapIdAndUserId(mapId, memberId)
                            .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));

                    mp.updateAuthority(requestDto.getMapAuthority());
                    log.info("지도 ID {}에서 사용자 ID {}의 권한을 {}로 변경했습니다.", mapId, memberId, requestDto.getMapAuthority());
                }
        );
    }


    /**
     * 멤버 강퇴. 컨트롤러는 MapMemberBanService.removeMembers를 거쳐 불러 강퇴 기록(#201)을 같은 트랜잭션에 남긴다.
     */
    public MapResponseDTO.RemoveMembers removeMembers(Long mapId, MapRequestDTO.RemoveMembers requestDto){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        // 지도 관리자(OWNER)만 멤버를 강퇴할 수 있다 (#154)
        validateOwner(mapId, userId);

        requestDto.getUserIds().stream().distinct().forEach(memberId -> {
            // 자기 자신은 강퇴 불가
            if (memberId.equals(userId)){
                throw new MapParticipationExceptionHandler(ErrorStatus.CANT_REMOVE_SELF);
            }

            // 존재하는 유저인지 확인
            if (!userRepository.existsById(memberId)) {
                throw new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS);
            }

            // 지도 참여 여부 확인
            MapParticipation mapParticipation = mapParticipationRepository.findByMapIdAndUserId(mapId, memberId)
                    .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));

            // 삭제
            mapParticipationRepository.delete(mapParticipation);

            log.info("지도 {}에서 사용자 {} 강퇴 완료", mapId, memberId);
        });

        List<MapParticipation> mapParticipations = mapParticipationRepository.findAllByMapId(mapId);

        return MapConverter.toRemoveMembersDTO(mapId, mapParticipations);
    }

    /** 지도 소유자 찾기 최대 인원 (#221) */
    static final int OWNER_SEARCH_LIMIT = 20;

    /** 닉네임 칸 길이(users.nickname length 100). 이보다 긴 검색어에 맞는 사람은 없다 */
    private static final int NICKNAME_MAX_LENGTH = 100;

    /**
     * 지도 소유자 찾기 (로그인 없이 가능, #221).
     * 검색어(앞뒤 공백 제거)가 닉네임에 들어 있고 찾기를 켠 지도를 소유(OWNER)한 사람을
     * 같은 닉네임 → 그 글자로 시작 → 나머지 순(같은 단계 안은 닉네임 순)으로 최대 20명. 로그인했으면 나는 뺀다.
     * 빈 값·공백·파라미터 없음·결과 없음은 빈 목록. %, _ 는 보통 글자. 차단 관계로는 거르지 않는다(#204 결정 유지).
     */
    @Transactional(readOnly = true)
    public MapResponseDTO.SearchOwners searchMapOwners(String nickname){
        if (nickname == null || nickname.isBlank()) {
            return new MapResponseDTO.SearchOwners(List.of());
        }
        String keyword = nickname.strip();
        if (keyword.length() > NICKNAME_MAX_LENGTH) {
            return new MapResponseDTO.SearchOwners(List.of());
        }

        String escaped = escapeLike(keyword);
        List<User> users = userRepository.searchDiscoverableOwners(
                "%" + escaped + "%",
                escaped + "%",
                keyword,
                findAuthenticatedUserIdOrNull(),
                MapRole.OWNER,
                org.springframework.data.domain.PageRequest.of(0, OWNER_SEARCH_LIMIT));

        List<MapResponseDTO.SearchOwner> ownerDtos = users.stream()
                .map(MapConverter::toSearchMapOwnersDTO)
                .toList();

        return new MapResponseDTO.SearchOwners(ownerDtos);
    }

    @Transactional(readOnly = true)
    public MapResponseDTO.SearchMaps searchMapList(){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        // 지도를 함께 읽어 지도마다 지도 행을 다시 조회하지 않는다 (#197 N+1 수정, thumbnailUrl도 같은 행)
        List<MapParticipation> mapParticipations = mapParticipationRepository.findAllWithMapByUserId(userId);

        // 해당 지도 ID들만 뽑아서 집계
        List<Long> mapIds = mapParticipations.stream()
                .map(mp -> mp.getMap().getId())
                .distinct()
                .collect(Collectors.toList());

        // 지도별 (마커 수, 참여자 수) 집계 가져오기
        java.util.Map<Long, MapParticipationRepository.MapStats> statsByMapId =
                mapParticipationRepository.countMapStatsByMapIds(mapIds).stream()
                        .collect(Collectors.toMap(
                                MapParticipationRepository.MapStats::getMapId,
                                it -> it
                        ));

        // 지도별 소유자(OWNER 참여 행의 사용자)를 한 번에 조회 (#182). 소유자가 여럿인 비정상 데이터면 먼저 생긴 참여 행을 쓴다
        java.util.Map<Long, User> ownerByMapId = mapIds.isEmpty()
                ? java.util.Map.of()
                : mapParticipationRepository.findAllWithUserByMapIdInAndRole(mapIds, MapRole.OWNER).stream()
                        .collect(Collectors.toMap(
                                mp -> mp.getMap().getId(),
                                MapParticipation::getUser,
                                (first, second) -> first
                        ));

        // 내가 차단한 사람이 소유자인 지도는 소유자 이름·사진을 가린다 (#204)
        Set<Long> blockedUserIds = mapIds.isEmpty()
                ? Set.of()
                : new HashSet<>(userRepository.findBlockedUserIdsByBlockerId(userId));

        List<MapResponseDTO.SearchMap> maps = mapParticipations.stream()
                .map(participation -> {
                    Map map = participation.getMap();
                    boolean isHost = participation.getRole() == MapRole.OWNER;

                    // 내가 소유자면 내 참여 행의 사용자, 아니면 그 지도의 소유자 (#182)
                    User owner = isHost ? participation.getUser() : ownerByMapId.get(map.getId());
                    if (owner == null) {
                        // 소유자 참여 행이 없는 지도(소유자 탈퇴 등): 목록 전체를 실패시키지 않고 탈퇴 회원 표시로 내보낸다
                        log.warn("[MapService - searchMapList] 소유자 참여 행이 없는 지도(ID: {})", map.getId());
                    }

                    MapParticipationRepository.MapStats stats = statsByMapId.get(map.getId());
                    long markerCount = (stats != null) ? stats.getMarkerCount() : 0L;
                    long participantCount = (stats != null) ? stats.getParticipantCount() : 0L;

                    boolean ownerBlocked = owner != null && !isHost && blockedUserIds.contains(owner.getId());
                    String ownerNickname = owner == null ? UserConstant.WITHDRAWN_USER_NICKNAME
                            : ownerBlocked ? UserConstant.BLOCKED_USER_NICKNAME
                            : owner.getNickname();

                    return MapConverter.toMapListDTO(
                            map,
                            ownerNickname,
                            owner != null && !ownerBlocked ? UserConverter.toProfileImageInfo(owner) : null,
                            isHost,
                            participation.getAuthority(), // 이미 불러온 내 참여 행의 권한 재사용 (추가 쿼리 없음, #137)
                            markerCount,
                            participantCount
                    );
                })
                .collect(Collectors.toList());

        return MapResponseDTO.SearchMaps.builder().maps(maps).build();
    }

    /**
     * 특정 소유자의 지도 목록 조회 (#136)
     * ownerId가 OWNER인 지도만 최신 생성 순으로, 조회자의 참여 여부(joined)와 참여 요청 상태(requestStatus)를 함께 돌려준다.
     * 지도 개수와 관계없이 소유 지도·집계·참여 여부·요청 상태를 각각 한 번씩 조회한다.
     */
    @Transactional(readOnly = true)
    public MapResponseDTO.OwnerMaps searchOwnerMaps(Long ownerId) {
        Long viewerId = AuthenticationUtil.getAuthenticatedUserId();

        User owner = userRepository.findById(ownerId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        // 찾기를 켠 지도만 (#221). 본인 ownerId로 불러도 같다(본인 전체 목록은 GET /api/map)
        List<Map> ownedMaps = mapRepository.findDiscoverableMapsByOwnerLatestFirst(ownerId, MapRole.OWNER);
        if (ownedMaps.isEmpty()) {
            return MapConverter.toOwnerMapsDTO(owner, List.of());
        }

        List<Long> mapIds = ownedMaps.stream()
                .map(Map::getId)
                .toList();

        // 지도별 (마커 수, 참여자 수)
        java.util.Map<Long, MapParticipationRepository.MapStats> statsByMapId =
                mapParticipationRepository.countMapStatsByMapIds(mapIds).stream()
                        .collect(Collectors.toMap(
                                MapParticipationRepository.MapStats::getMapId,
                                it -> it,
                                (a, b) -> a
                        ));

        // 조회자가 참여 중인 지도
        Set<Long> joinedMapIds = mapParticipationRepository.findAllByUserIdAndMapIdIn(viewerId, mapIds).stream()
                .map(mp -> mp.getMap().getId())
                .collect(Collectors.toSet());

        // 조회자 → 소유자 참여 요청 기록 (상태와 거절 시각을 함께 본다, #221)
        java.util.Map<Long, MapInvitation> requestByMapId =
                mapInvitationRepository.findAllBySenderIdAndReceiverIdAndMapIdIn(viewerId, ownerId, mapIds).stream()
                        .collect(Collectors.toMap(
                                invitation -> invitation.getMap().getId(),
                                invitation -> invitation,
                                (a, b) -> a
                        ));
        java.time.LocalDateTime now = java.time.LocalDateTime.now();

        List<MapResponseDTO.OwnerMap> maps = ownedMaps.stream()
                .map(map -> {
                    MapParticipationRepository.MapStats stats = statsByMapId.get(map.getId());
                    long markerCount = (stats != null) ? stats.getMarkerCount() : 0L;
                    long participantCount = (stats != null) ? stats.getParticipantCount() : 0L;

                    // 거절 24시간 안: DECLINED + 다시 요청할 수 있는 시각, 지나면(또는 거절 시각 없음) NONE + null (#221).
                    // 서버가 재요청을 허용하는 판단(reviveJoinRequest)과 같은 함수를 쓴다. DB 값은 그대로 DECLINED
                    MapInvitation request = requestByMapId.get(map.getId());
                    MapJoinRequestStatus requestStatus = MapJoinRequestStatus.from(request == null ? null : request.getStatus());
                    java.time.LocalDateTime retryAvailableAt = null;
                    if (requestStatus == MapJoinRequestStatus.DECLINED) {
                        if (isJoinRequestRetryBlocked(request, now)) {
                            retryAvailableAt = joinRequestRetryAvailableAt(request);
                        } else {
                            requestStatus = MapJoinRequestStatus.NONE;
                        }
                    }

                    return MapConverter.toOwnerMapDTO(
                            map,
                            markerCount,
                            participantCount,
                            joinedMapIds.contains(map.getId()),
                            requestStatus,
                            retryAvailableAt
                    );
                })
                .toList();

        log.debug("[MapService - searchOwnerMaps] 사용자(ID: {})가 소유자(ID: {})의 지도 {}개 조회", viewerId, ownerId, maps.size());
        return MapConverter.toOwnerMapsDTO(owner, maps);
    }

    /**
     * 로그인 사용자가 받은 대기 중(PENDING) 초대 목록 (#177)
     * 이미 참여 중인 지도의 것(소유자로서 받은 참여 요청 포함)은 빼고, 받은 시각 최신순.
     * 초대 건수와 관계없이 초대(지도·보낸 사람 포함) 1번 + 지도 집계 1번만 조회한다.
     */
    @Transactional(readOnly = true)
    public MapResponseDTO.ReceivedInvitations searchReceivedInvitations() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        List<MapInvitation> invitations = mapInvitationRepository.findReceivedInvitations(userId, InvitationStatus.PENDING);
        if (invitations.isEmpty()) {
            return MapConverter.toReceivedInvitationsDTO(List.of());
        }

        List<Long> mapIds = invitations.stream()
                .map(invitation -> invitation.getMap().getId())
                .distinct()
                .toList();

        java.util.Map<Long, MapParticipationRepository.MapStats> statsByMapId =
                mapParticipationRepository.countMapStatsByMapIds(mapIds).stream()
                        .collect(Collectors.toMap(
                                MapParticipationRepository.MapStats::getMapId,
                                it -> it,
                                (a, b) -> a
                        ));

        List<MapResponseDTO.ReceivedInvitation> items = invitations.stream()
                .map(invitation -> {
                    MapParticipationRepository.MapStats stats = statsByMapId.get(invitation.getMap().getId());
                    long markerCount = (stats != null) ? stats.getMarkerCount() : 0L;
                    long participantCount = (stats != null) ? stats.getParticipantCount() : 0L;
                    return MapConverter.toReceivedInvitationDTO(invitation, markerCount, participantCount);
                })
                .toList();

        log.debug("[MapService - searchReceivedInvitations] 사용자(ID: {})가 받은 대기 중 초대 {}건 조회", userId, items.size());
        return MapConverter.toReceivedInvitationsDTO(items);
    }

    /**
     * 지도 참여 요청 (#166, #198). 보낸 사람=요청자, 받는 사람=지도 소유자.
     * 검사 순서: 지도 없음 MAP400-1 → 소유자 없음 MAP_PARTICIPANT400-1 → 자기 지도 MAP_INVITATION400-4
     * → 이미 참여 중 MAP_PARTICIPANT400-2 → 찾기 허용 꺼짐 MAP_INVITATION400-7(#221) → 소유자가 요청자를 차단 MAP_INVITATION400-6(#204)
     * → 대기 중 요청 MAP_INVITATION400-3 → 거절 24시간 안 MAP_INVITATION400-5.
     * 거절(24시간 지남)·수락 뒤 강퇴된 기록은 새 행 대신 PENDING으로 되살린다(유일 제약 유지). 저장·되살림 뒤 소유자에게 알림.
     */
    public void requestMapShare(Long mapId){
        Long senderId = AuthenticationUtil.getAuthenticatedUserId();

        // 지도 존재 여부 확인
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));

        // 지도에 참여 중인 관리자 가져오기
        MapParticipation mapParticipation = mapParticipationRepository.findByMapIdAndRole(mapId, MapRole.OWNER)
                .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));

        User receiver = mapParticipation.getUser();

        if(senderId.equals(receiver.getId())) {
            throw new MapParticipationExceptionHandler(ErrorStatus.CANT_INVITE_SELF);
        }

        // 이미 참여 중인 지도에는 요청할 수 없다 (#198)
        if (mapParticipationRepository.existsByMapIdAndUserId(mapId, senderId)) {
            throw new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS);
        }

        // 찾기 허용이 꺼진 지도는 새 참여 요청을 받지 않는다 (#221). 지도의 성질이라 누구에게나 같은 답이 나가도록
        // 차단 검사보다 먼저 본다(꺼진 지도에서 차단당한 사람만 다른 코드를 받지 않게). 이미 들어온 요청은 그대로 둔다
        if (!map.isDiscoverable()) {
            log.info("[MapService - requestMapShare] 찾기 허용이 꺼진 지도(ID: {})에 사용자(ID: {})가 참여 요청해 거절", mapId, senderId);
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_JOIN_REQUEST_NOT_DISCOVERABLE);
        }

        // 지도 소유자가 요청자를 차단했으면 막는다 (#204). 대기·24시간 검사보다 먼저 봐서
        // 차단 때 거절로 닫힌 요청을 다시 보내도 400-5가 아니라 같은 코드가 나가게 한다
        if (userRepository.isBlocking(receiver.getId(), senderId)) {
            log.info("[MapService - requestMapShare] 소유자(ID: {})가 요청자(ID: {})를 차단해 참여 요청 거절", receiver.getId(), senderId);
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_BLOCKED);
        }

        MapInvitation mapInvitation = reviveJoinRequest(mapId, senderId, receiver.getId())
                .orElseGet(() -> {
                    User sender = userRepository.findById(senderId)
                            .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
                    return mapInvitationRepository.save(MapInvitation.builder()
                            .map(map)
                            .sender(sender)
                            .receiver(receiver)
                            .status(InvitationStatus.PENDING)
                            .build());
                });

        notifyJoinRequest(mapInvitation, map, receiver);
    }

    private User getAuthenticatedUser() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        log.info("[MapService - getAuthenticatedUser] 로그인한 사용자 ID = {}", userId);
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
    }

    /** LIKE 패턴에서 %, _, ! 를 보통 글자로 쓰도록 '!'를 앞에 붙인다 (#221, JPQL ESCAPE '!'). 백슬래시는 MySQL 문자열 해석 문제로 쓰지 않는다 */
    static String escapeLike(String s) {
        return s.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    /**
     * 로그인 없이 쓰는 API에서 조회자 id를 읽는다(#221). 토큰이 없으면 null.
     * 만료·잘못된 토큰은 이 전에 필터에서 401로 막힌다. config/auth(보호 영역)는 고치지 않으려고 여기서 예외를 null로 바꾼다.
     */
    private Long findAuthenticatedUserIdOrNull() {
        try {
            return AuthenticationUtil.getAuthenticatedUserId();
        } catch (UserExceptionHandler e) {
            return null;
        }
    }

    private Map getMapById(Long mapId) {
        log.info("[MapService - getMapById] 조회할 지도 ID = {}", mapId);
        return mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));
    }

    /**
     * 지도가 존재하고, 요청자가 그 지도의 관리자(OWNER)인지 확인한다.
     * 지도 없음: MAP_NOT_EXISTS, 참여하지 않음: MAP_PARTICIPANT_NOT_EXISTS, 관리자 아님: MAP_NOT_OWNER
     */
    private MapParticipation validateOwner(Long mapId, Long userId) {
        getMapById(mapId);
        MapParticipation participation = validateParticipation(mapId, userId);
        if (participation.getRole() != MapRole.OWNER) {
            log.debug("[MapService - validateOwner] 사용자(ID: {})는 지도(ID: {})의 소유자가 아님", userId, mapId);
            throw new MapExceptionHandler(ErrorStatus.MAP_NOT_OWNER);
        }
        return participation;
    }

    private MapParticipation validateParticipation(Long mapId, Long userId) {
        log.info("[MapService - validateParticipation] 지도 ID = {}, 사용자 ID = {} 참여 여부 검증 시작", mapId, userId);
        return mapParticipationRepository.findByMapIdAndUserId(mapId, userId)
                .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));
    }

    private void validateAuthority(MapAuthority userAuthority, MapAuthority... allowedAuthorities) {
        log.info("[MapService - validateAuthority] 현재 권한 = {}, 허용된 권한 목록 = {}", userAuthority, Arrays.toString(allowedAuthorities));
        for (MapAuthority authority : allowedAuthorities) {
            if (userAuthority == authority) return;
        }

        log.warn("[MapService - validateAuthority] 권한 없음: {}", userAuthority);
        throw new MapExceptionHandler(ErrorStatus.MAP_FORBIDDEN_AUTHORITY);
    }

    // ===== #198 지도 참여 요청: 받은 요청 목록·취소·재요청·알림 =====

    /** 거절된 참여 요청을 다시 보낼 수 있을 때까지의 시간 (#198) */
    static final java.time.Duration JOIN_REQUEST_RETRY_AFTER = java.time.Duration.ofHours(24);

    /**
     * 거절된 참여 요청을 다시 보낼 수 있는 시각 = 거절 시각(updatedAt) + 24시간 (#221).
     * DECLINED가 아니거나 거절 시각이 없으면 null(= 대기 없음).
     * DECLINED 행은 updateStatus로만 바뀌므로 updatedAt이 DECLINED가 된 시각(소유자 거절 또는 #204 차단)이다.
     */
    static java.time.LocalDateTime joinRequestRetryAvailableAt(MapInvitation request) {
        if (request.getStatus() != InvitationStatus.DECLINED || request.getUpdatedAt() == null) {
            return null;
        }
        return request.getUpdatedAt().plus(JOIN_REQUEST_RETRY_AFTER);
    }

    /**
     * 지금(now) 다시 요청하면 24시간 대기에 걸리는지 (#221). 재요청 허용(reviveJoinRequest)과 남의 지도 목록 표시가 함께 쓴다.
     * 정확히 24시간이 된 순간부터 허용(#198의 updatedAt.isAfter(now - 24h)와 같은 경계).
     */
    static boolean isJoinRequestRetryBlocked(MapInvitation request, java.time.LocalDateTime now) {
        java.time.LocalDateTime availableAt = joinRequestRetryAvailableAt(request);
        return availableAt != null && now.isBefore(availableAt);
    }

    /**
     * 지도 소유자가 받은 대기 중(PENDING) 참여 요청 목록 (#198)
     * 내가 OWNER인 지도에 온 요청만, 요청자가 이미 참여 중인 것은 빼고, 요청 시각 최신순. 쿼리 1번(지도·요청자 JOIN FETCH).
     */
    @Transactional(readOnly = true)
    public MapResponseDTO.ReceivedJoinRequests searchReceivedJoinRequests() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();

        List<MapResponseDTO.ReceivedJoinRequest> items = mapInvitationRepository
                .findReceivedJoinRequests(userId, InvitationStatus.PENDING, MapRole.OWNER).stream()
                .map(MapConverter::toReceivedJoinRequestDTO)
                .toList();

        log.debug("[MapService - searchReceivedJoinRequests] 사용자(ID: {})가 받은 대기 중 참여 요청 {}건 조회", userId, items.size());
        return MapConverter.toReceivedJoinRequestsDTO(items);
    }

    /**
     * 요청자가 자기 대기 중 참여 요청을 취소한다 (#198). 기록을 지운다(상태 값을 늘리지 않기 위해).
     * 지도 없음 MAP400-1, 소유자 없음 MAP_PARTICIPANT400-1, 내 요청 없음 MAP_INVITATION400-1, 이미 처리됨 MAP_INVITATION400-2.
     * 대상이 (이 지도, 보낸 사람=나, 받는 사람=소유자) 기록이라 요청자 본인만 취소할 수 있다.
     */
    public void cancelJoinRequest(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        getMapById(mapId);

        MapParticipation ownerParticipation = mapParticipationRepository.findByMapIdAndRole(mapId, MapRole.OWNER)
                .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));

        MapInvitation joinRequest = mapInvitationRepository
                .findByMapIdAndSenderIdAndReceiverId(mapId, userId, ownerParticipation.getUser().getId())
                .orElseThrow(() -> new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_NOT_EXISTS));

        if (joinRequest.getStatus() != InvitationStatus.PENDING) {
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_ALREADY_PROCESSED);
        }

        mapInvitationRepository.delete(joinRequest);
        log.debug("[MapService - cancelJoinRequest] 사용자(ID: {})가 지도(ID: {}) 참여 요청(ID: {})을 취소", userId, mapId, joinRequest.getId());
    }

    /**
     * 같은 (지도, 요청자, 소유자) 기록이 있으면 규칙대로 처리한다 (#198).
     * PENDING → MAP_INVITATION400-3, 거절 뒤 24시간 안 → MAP_INVITATION400-5,
     * 그 밖(거절 24시간 지남, 수락 뒤 강퇴·나감)은 PENDING으로 되살려 돌려준다. 기록이 없으면 빈 값.
     */
    private Optional<MapInvitation> reviveJoinRequest(Long mapId, Long senderId, Long ownerId) {
        Optional<MapInvitation> existing = mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(mapId, senderId, ownerId);
        if (existing.isEmpty()) {
            return Optional.empty();
        }

        MapInvitation joinRequest = existing.get();
        if (joinRequest.getStatus() == InvitationStatus.PENDING) {
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_INVITATION_ALREADY_EXISTS);
        }
        if (isJoinRequestRetryBlocked(joinRequest, java.time.LocalDateTime.now())) {
            throw new MapInvitationExceptionHandler(ErrorStatus.MAP_JOIN_REQUEST_RETRY_TOO_SOON);
        }

        log.debug("[MapService - reviveJoinRequest] 참여 요청(ID: {})을 {}에서 PENDING으로 되살림", joinRequest.getId(), joinRequest.getStatus());
        joinRequest.updateStatus(InvitationStatus.PENDING);
        return Optional.of(joinRequest);
    }

    /**
     * 수락한 기록의 반대 방향(초대 ↔ 참여 요청) 기록이 PENDING이면 ACCEPTED로 닫는다 (#198).
     * 닫지 않으면 강퇴 뒤 예전 대기 기록이 목록에 다시 나타난다. 거절·수락된 반대 기록은 그대로 둔다.
     */
    private void closeOppositePendingRecord(MapInvitation accepted) {
        mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(
                        accepted.getMap().getId(), accepted.getReceiver().getId(), accepted.getSender().getId())
                .filter(opposite -> opposite.getStatus() == InvitationStatus.PENDING)
                .ifPresent(opposite -> {
                    log.debug("[MapService - closeOppositePendingRecord] 반대 방향 대기 기록(ID: {})을 ACCEPTED로 닫음", opposite.getId());
                    opposite.updateStatus(InvitationStatus.ACCEPTED);
                });
    }

    /**
     * 소유자에게 참여 요청 알림 (#198). @Async 스레드에는 영속성 컨텍스트가 없으므로 받는 사람을 먼저 초기화해 넘긴다.
     */
    private void notifyJoinRequest(MapInvitation joinRequest, Map map, User owner) {
        org.hibernate.Hibernate.initialize(owner);
        User requester = joinRequest.getSender();
        fcmService.sendToUser(
                NotificationType.MAP_JOIN_REQUEST,
                owner,
                requester.getNickname(),
                map.getTitle(),
                joinRequest.getId(),
                FcmService.extraData(
                        "requesterId", requester.getId(),
                        "requesterNickname", requester.getNickname(),
                        "mapId", map.getId(),
                        "mapName", map.getTitle()));
    }

    /**
     * 요청자에게 참여 요청 수락 알림 (#198). 받는 사람(요청자)은 지연 로딩 프록시일 수 있어 먼저 초기화한다.
     */
    private void notifyJoinRequestAccepted(MapInvitation joinRequest, User owner) {
        User requester = joinRequest.getSender();
        org.hibernate.Hibernate.initialize(requester);
        Map map = joinRequest.getMap();
        fcmService.sendToUser(
                NotificationType.MAP_JOIN_ACCEPTED,
                requester,
                owner.getNickname(),
                map.getTitle(),
                joinRequest.getId(),
                FcmService.extraData(
                        "mapId", map.getId(),
                        "mapName", map.getTitle(),
                        "ownerNickname", owner.getNickname()));
    }
}
