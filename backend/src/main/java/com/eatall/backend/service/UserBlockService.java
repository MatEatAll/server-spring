package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.converter.UserConverter;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.UserBlock;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.UserBlockRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.blockdto.UserBlockResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 사용자 차단·풀기·목록 (#204, 설계 §3). 차단은 '그 사람이 나에게 다가오는 것'을 막는 한 방향 기능이다.
 * 차단의 효과(리뷰 숨김, 이름 가림, 알림 제외, 초대·참여 요청·링크 참여 막기)는 각 서비스가 UserRepository·MapParticipationRepository의
 * 차단 조회로 처리한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserBlockService {

    private final UserBlockRepository userBlockRepository;
    private final UserRepository userRepository;
    private final MapInvitationRepository mapInvitationRepository;

    /**
     * 차단. 자기 자신 BLOCK400-1 → 없는 사용자(나·상대) USER400-1. 이미 차단했으면 새로 저장하지 않고 처음 시각을 준다(멱등).
     * 같은 트랜잭션에서 상대가 나에게 보낸 대기 기록(초대·참여 요청)을 DECLINED로 닫는다(알림 없음). 내가 보낸 기록은 그대로 둔다.
     */
    @Transactional
    public UserBlockResponseDTO.Block block(Long blockerId, Long targetId) {
        if (blockerId.equals(targetId)) {
            throw new UserExceptionHandler(ErrorStatus.BLOCK_SELF);
        }
        User blocker = findUser(blockerId);
        User target = findUser(targetId);

        UserBlock block = userBlockRepository.findByBlockerIdAndBlockedId(blockerId, targetId)
                .orElseGet(() -> {
                    log.info("[UserBlockService - block] 사용자(ID: {})가 사용자(ID: {})를 차단", blockerId, targetId);
                    return userBlockRepository.save(UserBlock.builder().blocker(blocker).blocked(target).build());
                });

        List<MapInvitation> pendingFromTarget = mapInvitationRepository
                .findAllBySenderIdAndReceiverIdAndStatus(targetId, blockerId, InvitationStatus.PENDING);
        pendingFromTarget.forEach(record -> record.updateStatus(InvitationStatus.DECLINED));
        if (!pendingFromTarget.isEmpty()) {
            log.debug("[UserBlockService - block] 차단당한 사용자(ID: {})가 보낸 대기 기록 {}건을 DECLINED로 닫음", targetId, pendingFromTarget.size());
        }

        return UserBlockResponseDTO.Block.builder()
                .blockedUserId(targetId)
                .blockedAt(block.getCreatedAt())
                .build();
    }

    /**
     * 차단 풀기. 차단하지 않은 사람이어도 성공(멱등). 차단 때 닫은 초대·참여 요청은 되살리지 않는다.
     */
    @Transactional
    public void unblock(Long blockerId, Long targetId) {
        findUser(blockerId);
        int deleted = userBlockRepository.deleteByBlockerIdAndBlockedId(blockerId, targetId);
        log.info("[UserBlockService - unblock] 사용자(ID: {})가 사용자(ID: {}) 차단 풀기 (지운 행 {})", blockerId, targetId, deleted);
    }

    /**
     * 내가 차단한 목록. 차단 시각 최신순, 쿼리 1번(차단당한 사람 JOIN FETCH). 이름·사진은 가리지 않는다(누구인지 알아야 풀 수 있음).
     */
    @Transactional(readOnly = true)
    public UserBlockResponseDTO.BlockedUsers getBlockedUsers(Long blockerId) {
        findUser(blockerId);
        List<UserBlockResponseDTO.BlockedUser> items = userBlockRepository.findAllWithBlockedByBlockerId(blockerId).stream()
                .map(block -> UserBlockResponseDTO.BlockedUser.builder()
                        .userId(block.getBlocked().getId())
                        .nickname(block.getBlocked().getNickname())
                        .profileImage(UserConverter.toProfileImageInfo(block.getBlocked()))
                        .blockedAt(block.getCreatedAt())
                        .build())
                .toList();
        return UserBlockResponseDTO.BlockedUsers.builder().blockedUsers(items).build();
    }

    private User findUser(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));
    }
}
