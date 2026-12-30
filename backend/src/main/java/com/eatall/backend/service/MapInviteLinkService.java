package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.MapInviteLinkExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.UserConverter;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.MapInviteLink;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapInviteLinkRepository;
import com.eatall.backend.repository.MapMemberBanRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Optional;

/**
 * 지도 초대 링크 (#201)
 * - 만들기·지금 링크 조회·끄기: 지도 소유자(OWNER)만. 검사 순서 지도 없음 MAP400-1 → 비참여 MAP_PARTICIPANT400-1 → 소유자 아님 MAP400-3.
 * - 정보 조회: 로그인 없이. 링크 상태는 없음 MAP_INVITE_LINK400-1 → 꺼짐 400-3 → 만료 400-2 순으로 보고, 쓸 수 없는 링크에는 지도 정보를 주지 않는다.
 * - 참여: 로그인 필요. 링크 상태 → 이미 멤버 MAP_PARTICIPANT400-2(+result.mapId) → 강퇴됨 MAP_INVITE_LINK400-4 → 지도 기본 권한의 MEMBER로 참여.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MapInviteLinkService {

    static final long DEFAULT_VALID_DAYS = 7;
    static final String DEFAULT_BASE_URL = "https://mateatall.com/invite/";
    private static final int TOKEN_BYTES = 32; // Base64 URL-safe 패딩 없이 43자, 256비트
    private static final int TOKEN_ATTEMPTS = 3;

    private final MapRepository mapRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final MapInvitationRepository mapInvitationRepository;
    private final MapInviteLinkRepository mapInviteLinkRepository;
    private final MapMemberBanRepository mapMemberBanRepository;
    private final UserRepository userRepository;

    private final SecureRandom secureRandom = new SecureRandom();

    // 비밀 값이 아닌 설정. application*.yml에 줄이 없으면 코드 기본값을 쓴다(환경 변수 MAP_INVITELINK_VALIDDAYS 등으로 바꿀 수 있음)
    @Value("${map.invite-link.valid-days:" + DEFAULT_VALID_DAYS + "}")
    private long validDays = DEFAULT_VALID_DAYS;

    @Value("${map.invite-link.base-url:" + DEFAULT_BASE_URL + "}")
    private String baseUrl = DEFAULT_BASE_URL;

    private Clock clock = Clock.systemDefaultZone();

    // ===== 소유자: 만들기·지금 링크·끄기 =====

    /**
     * 쓸 수 있는 링크가 있으면 그대로(기간 연장 없음), 없으면 새로 만든다.
     * 지도 행을 잠가 동시에 두 번 불러도 쓸 수 있는 링크는 하나만 생긴다.
     */
    public MapResponseDTO.InviteLink createInviteLink(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        Map map = mapRepository.findByIdForUpdate(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));
        MapParticipation owner = validateOwnerParticipation(mapId, userId);

        LocalDateTime now = now();
        Optional<MapInviteLink> active = findActive(mapId, now);
        if (active.isPresent()) {
            log.debug("[MapInviteLinkService - createInviteLink] 지도(ID: {}) 쓸 수 있는 링크({}…) 재사용", mapId, tokenPrefix(active.get().getToken()));
            return toInviteLinkDTO(active.get());
        }

        MapInviteLink link = mapInviteLinkRepository.save(MapInviteLink.builder()
                .map(map)
                .createdBy(owner.getUser())
                .token(newUniqueToken())
                .expiresAt(now.truncatedTo(ChronoUnit.SECONDS).plusDays(effectiveValidDays()))
                .build());
        log.info("[MapInviteLinkService - createInviteLink] 사용자(ID: {})가 지도(ID: {}) 초대 링크({}…) 생성", userId, mapId, tokenPrefix(link.getToken()));
        return toInviteLinkDTO(link);
    }

    @Transactional(readOnly = true)
    public MapResponseDTO.InviteLink getActiveInviteLink(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        getMap(mapId);
        validateOwnerParticipation(mapId, userId);

        return findActive(mapId, now())
                .map(this::toInviteLinkDTO)
                .orElseGet(MapInviteLinkService::inactiveDTO);
    }

    /**
     * 쓸 수 있는 링크를 끈다. 없어도 성공(멱등). 끈 링크로는 조회·참여가 안 되고(MAP_INVITE_LINK400-3), 다시 만들면 새 링크다.
     */
    public MapResponseDTO.InviteLink disableInviteLink(Long mapId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        getMap(mapId);
        validateOwnerParticipation(mapId, userId);

        LocalDateTime now = now();
        List<MapInviteLink> actives = mapInviteLinkRepository.findActiveByMapId(mapId, now);
        actives.forEach(link -> link.disable(now));
        log.info("[MapInviteLinkService - disableInviteLink] 사용자(ID: {})가 지도(ID: {}) 초대 링크 {}개 끔", userId, mapId, actives.size());
        return inactiveDTO();
    }

    // ===== 링크를 받은 사람: 정보 조회·참여 =====

    /**
     * 로그인 없이 부를 수 있다(경로가 /api/map/** 아래라 Security 설정 변경 없음). 로그인 여부와 관계없이 같은 응답이다.
     */
    @Transactional(readOnly = true)
    public MapResponseDTO.InviteLinkInfo getInviteLinkInfo(String token) {
        MapInviteLink link = findUsableLink(token);
        Map map = link.getMap();

        long markerCount = 0L;
        long participantCount = 0L;
        List<MapParticipationRepository.MapStats> stats = mapParticipationRepository.countMapStatsByMapIds(List.of(map.getId()));
        if (!stats.isEmpty()) {
            markerCount = stats.get(0).getMarkerCount();
            participantCount = stats.get(0).getParticipantCount();
        }

        User owner = mapParticipationRepository.findByMapIdAndRole(map.getId(), MapRole.OWNER)
                .map(MapParticipation::getUser)
                .orElse(null);

        return MapResponseDTO.InviteLinkInfo.builder()
                .mapTitle(map.getTitle())
                .mapDescription(map.getDescription())
                .ownerNickname(owner != null ? owner.getNickname() : UserConstant.WITHDRAWN_USER_NICKNAME)
                .ownerProfileImage(owner != null ? UserConverter.toProfileImageInfo(owner) : null)
                .markerCount(markerCount)
                .participantCount(participantCount)
                .expiresAt(link.getExpiresAt())
                .build();
    }

    public MapResponseDTO.InviteLinkJoin joinByInviteLink(String token) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        MapInviteLink link = findUsableLink(token);
        Long mapId = link.getMap().getId();
        // 같은 사람이 거의 동시에 두 번 눌러도 참여 행이 둘 생기지 않게 지도 행을 잠근다
        Map map = mapRepository.findByIdForUpdate(mapId)
                .orElseThrow(() -> new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_NOT_EXISTS));

        if (mapParticipationRepository.existsByMapIdAndUserId(mapId, userId)) {
            throw new MapInviteLinkExceptionHandler(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS,
                    MapResponseDTO.InviteLinkAlreadyMember.builder().mapId(mapId).build());
        }
        if (mapMemberBanRepository.existsByMapIdAndUserId(mapId, userId)) {
            log.info("[MapInviteLinkService - joinByInviteLink] 강퇴된 사용자(ID: {})의 지도(ID: {}) 링크 참여 거절", userId, mapId);
            throw new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_BANNED);
        }

        // 지도 소유자가 나를 차단했으면 링크로도 들어올 수 없다 (#204). 참여 요청(/share)과 같은 조건이고,
        // 코드는 링크 화면이 이미 처리하는 '링크로 참여할 수 없음'(강퇴와 같은 400-4)을 써서 차단 사실을 따로 드러내지 않는다
        Optional<Long> ownerId = mapParticipationRepository.findByMapIdAndRole(mapId, MapRole.OWNER)
                .map(owner -> owner.getUser().getId());
        if (ownerId.isPresent() && userRepository.isBlocking(ownerId.get(), userId)) {
            log.info("[MapInviteLinkService - joinByInviteLink] 소유자가 차단한 사용자(ID: {})의 지도(ID: {}) 링크 참여 거절", userId, mapId);
            throw new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_BANNED);
        }

        MapAuthority authority = MapService.defaultAuthorityOf(map);
        mapParticipationRepository.save(MapParticipation.builder()
                .map(map)
                .user(user)
                .authority(authority)
                .role(MapRole.MEMBER)
                .build());

        ownerId.ifPresent(id -> closePendingRecords(mapId, id, userId));

        log.info("[MapInviteLinkService - joinByInviteLink] 사용자(ID: {})가 초대 링크({}…)로 지도(ID: {})에 {} 권한으로 참여",
                userId, tokenPrefix(token), mapId, authority);
        return MapResponseDTO.InviteLinkJoin.builder()
                .mapId(mapId)
                .authority(authority)
                .build();
    }

    // ===== 내부 =====

    /**
     * 없음 400-1 → 꺼짐 400-3 → 만료 400-2. 꺼짐을 만료보다 먼저 본다.
     */
    private MapInviteLink findUsableLink(String token) {
        MapInviteLink link = Optional.ofNullable(token)
                .flatMap(mapInviteLinkRepository::findByToken)
                .orElseThrow(() -> new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_NOT_EXISTS));
        if (link.isDisabled()) {
            throw new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_DISABLED);
        }
        if (link.isExpiredAt(now())) {
            throw new MapInviteLinkExceptionHandler(ErrorStatus.MAP_INVITE_LINK_EXPIRED);
        }
        return link;
    }

    /**
     * 링크로 참여한 사람과 소유자 사이의 대기 중 초대·참여 요청(양방향)을 ACCEPTED로 닫는다.
     * 닫지 않으면 받은 초대·참여 요청 목록에 남고, 나중에 강퇴되면 옛 대기 기록이 다시 나타난다(#198과 같은 이유).
     */
    private void closePendingRecords(Long mapId, Long ownerId, Long userId) {
        closeIfPending(mapId, ownerId, userId);
        closeIfPending(mapId, userId, ownerId);
    }

    private void closeIfPending(Long mapId, Long senderId, Long receiverId) {
        mapInvitationRepository.findByMapIdAndSenderIdAndReceiverId(mapId, senderId, receiverId)
                .filter(record -> record.getStatus() == InvitationStatus.PENDING)
                .ifPresent(record -> {
                    log.debug("[MapInviteLinkService - closePendingRecords] 대기 기록(ID: {})을 ACCEPTED로 닫음", record.getId());
                    record.updateStatus(InvitationStatus.ACCEPTED);
                });
    }

    private Map getMap(Long mapId) {
        return mapRepository.findById(mapId)
                .orElseThrow(() -> new MapExceptionHandler(ErrorStatus.MAP_NOT_EXISTS));
    }

    private MapParticipation validateOwnerParticipation(Long mapId, Long userId) {
        MapParticipation participation = mapParticipationRepository.findByMapIdAndUserId(mapId, userId)
                .orElseThrow(() -> new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS));
        if (participation.getRole() != MapRole.OWNER) {
            throw new MapExceptionHandler(ErrorStatus.MAP_NOT_OWNER);
        }
        return participation;
    }

    private Optional<MapInviteLink> findActive(Long mapId, LocalDateTime now) {
        return mapInviteLinkRepository.findActiveByMapId(mapId, now).stream().findFirst();
    }

    private String newUniqueToken() {
        for (int i = 0; i < TOKEN_ATTEMPTS; i++) {
            String token = newToken();
            if (!mapInviteLinkRepository.existsByToken(token)) {
                return token;
            }
        }
        // 256비트 무작위 값이 세 번 연속 겹치는 일은 사실상 없다
        throw new IllegalStateException("초대 링크 값을 만들지 못했습니다.");
    }

    String newToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private long effectiveValidDays() {
        if (validDays <= 0) {
            log.warn("[MapInviteLinkService] map.invite-link.valid-days 값({})이 1보다 작아 기본값 {}일을 씀", validDays, DEFAULT_VALID_DAYS);
            return DEFAULT_VALID_DAYS;
        }
        return validDays;
    }

    private MapResponseDTO.InviteLink toInviteLinkDTO(MapInviteLink link) {
        return MapResponseDTO.InviteLink.builder()
                .active(true)
                .token(link.getToken())
                .inviteUrl(baseUrl + link.getToken())
                .expiresAt(link.getExpiresAt())
                .createdAt(link.getCreatedAt())
                .build();
    }

    private static MapResponseDTO.InviteLink inactiveDTO() {
        return MapResponseDTO.InviteLink.builder().active(false).build();
    }

    private LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    // 로그에는 링크 값 앞 6자만 남긴다
    private static String tokenPrefix(String token) {
        if (token == null) {
            return "";
        }
        return token.length() <= 6 ? token : token.substring(0, 6);
    }
}
