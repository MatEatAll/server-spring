package com.eatall.backend.service;

import com.eatall.backend.repository.ChatMessageRepository;
import com.eatall.backend.repository.ChatReadStatusRepository;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.ReportRepository;
import com.eatall.backend.repository.ReviewRepository;
import com.eatall.backend.repository.UserBlockRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 회원 탈퇴 전 정리(#212). users 행을 지우기 전에, 그 행을 가리키지만 User 쪽 cascade가 없는 데이터를 정리한다.
 * - 리뷰·마커(지운 마커 포함): 지우지 않고 작성자만 비운다 → 다른 멤버에게 "존재하지 않는 회원입니다"로 보인다.
 * - 문의 채팅: 그 회원이 고객인 방의 읽음 표시·메시지·방을 지우고, 다른 방에 남긴 읽음 표시도 지운다.
 *   다른 방에 보낸 메시지(관리자 계정의 답장)는 남기고 보낸 사람만 비운다.
 * - 신고(#204): 그 회원이 한 신고는 남기고 신고자만 비운다.
 * 지도 참여·초대·받은 알림은 User 쪽 cascade로 users 행과 함께 지워진다(UserService.withdraw).
 * 엔티티 칸·제약은 바꾸지 않는다(리뷰·마커 작성자 칸은 원래 null 허용 매핑).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class UserWithdrawalCleaner {

    private final ReviewRepository reviewRepository;
    private final MarkerRepository markerRepository;
    private final ChatReadStatusRepository chatReadStatusRepository;
    private final ChatMessageRepository chatMessageRepository;
    private final ChatRoomRepository chatRoomRepository;
    private final UserBlockRepository userBlockRepository;
    private final ReportRepository reportRepository;

    /**
     * 탈퇴 트랜잭션 안에서만 부른다(users 삭제와 같은 트랜잭션이어야 중간 실패 때 함께 롤백된다).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Result detachContents(Long userId) {
        int reviews = reviewRepository.clearUserByUserId(userId);
        int markers = markerRepository.clearUserByUserId(userId);

        // 순서: 읽음 표시 → 고객 방 메시지 → 남은 메시지 보낸 사람 비우기 → 방
        int readStatuses = chatReadStatusRepository.deleteAllForWithdrawnUser(userId);
        int roomMessages = chatMessageRepository.deleteAllInRoomsOfCustomer(userId);
        int detachedMessages = chatMessageRepository.clearSenderByUserId(userId);
        int rooms = chatRoomRepository.deleteAllByCustomerIdForWithdrawal(userId);

        // 사용자 차단(#204): 그 회원이 차단한 행·차단당한 행을 지운다(외래 키 ON DELETE CASCADE와 이중 대비)
        int blocks = userBlockRepository.deleteAllInvolvingUser(userId);
        log.info("[UserWithdrawalCleaner - detachContents] userId: {}, 지운 차단 행 {}", userId, blocks);

        // 신고(#204): 그 회원이 한 신고는 지우지 않고 신고자만 비운다(운영 기록 보존, 외래 키 ON DELETE SET NULL과 이중 대비).
        // 그 회원이 신고당한 기록은 외래 키가 없어 그대로 남는다
        int reports = reportRepository.clearReporterByUserId(userId);
        log.info("[UserWithdrawalCleaner - detachContents] userId: {}, 신고자 비운 신고 {}", userId, reports);

        Result result = new Result(reviews, markers, rooms, roomMessages, readStatuses, detachedMessages);
        log.info("[UserWithdrawalCleaner - detachContents] userId: {}, 작성자 비운 리뷰 {}, 마커 {}, "
                        + "지운 문의 방 {}, 메시지 {}, 읽음 표시 {}, 보낸 사람 비운 메시지 {}",
                userId, reviews, markers, rooms, roomMessages, readStatuses, detachedMessages);
        return result;
    }

    public record Result(int detachedReviews, int detachedMarkers, int deletedChatRooms,
                         int deletedChatMessages, int deletedChatReadStatuses, int detachedChatMessages) {
    }
}
