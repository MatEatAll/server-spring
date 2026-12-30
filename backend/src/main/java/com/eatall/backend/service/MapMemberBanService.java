package com.eatall.backend.service;

import com.eatall.backend.domain.mapping.MapMemberBan;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapMemberBanRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 강퇴 기록(map_member_ban) 넣기·지우기 (#201).
 * 멤버 강퇴와 초대·참여 요청 수락은 MapService가 하고, 이 서비스가 같은 트랜잭션 안에서 감싸 강퇴 기록을 함께 처리한다.
 * 기존 MapService의 규칙·응답·오류 코드는 그대로다. 컨트롤러는 강퇴·수락을 이 서비스로 부른다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MapMemberBanService {
    private final MapService mapService;
    private final MapMemberBanRepository mapMemberBanRepository;
    private final MapRepository mapRepository;
    private final UserRepository userRepository;

    /**
     * 멤버 강퇴 + 강퇴 기록. 한 명이라도 실패하면 MapService가 예외를 던져 강퇴·기록 모두 롤백된다.
     */
    public MapResponseDTO.RemoveMembers removeMembers(Long mapId, MapRequestDTO.RemoveMembers requestDto) {
        MapResponseDTO.RemoveMembers result = mapService.removeMembers(mapId, requestDto);
        requestDto.getUserIds().stream().distinct().forEach(memberId -> recordBan(mapId, memberId));
        return result;
    }

    /**
     * 초대·참여 요청 수락 + 강퇴 기록 지우기. 소유자가 직접 초대했거나 참여 요청을 받아 준 것이므로 다시 받아들인 것으로 본다.
     */
    public void acceptInvitation(Long mapInvitationId) {
        MapParticipation participation = mapService.acceptInvitation(mapInvitationId);
        Long mapId = participation.getMap().getId();
        Long userId = participation.getUser().getId();
        int deleted = mapMemberBanRepository.deleteByMapIdAndUserId(mapId, userId);
        if (deleted > 0) {
            log.debug("[MapMemberBanService - acceptInvitation] 지도(ID: {}) 사용자(ID: {}) 강퇴 기록 삭제", mapId, userId);
        }
    }

    private void recordBan(Long mapId, Long userId) {
        if (mapMemberBanRepository.existsByMapIdAndUserId(mapId, userId)) {
            return;
        }
        mapMemberBanRepository.save(MapMemberBan.builder()
                .map(mapRepository.getReferenceById(mapId))
                .user(userRepository.getReferenceById(userId))
                .build());
        log.debug("[MapMemberBanService - recordBan] 지도(ID: {}) 사용자(ID: {}) 강퇴 기록", mapId, userId);
    }
}
