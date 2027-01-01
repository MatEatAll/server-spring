package com.eatall.backend.service;

import com.eatall.backend.domain.enums.WithdrawContents;
import com.eatall.backend.repository.ChatMessageRepository;
import com.eatall.backend.repository.ChatReadStatusRepository;
import com.eatall.backend.repository.ChatRoomRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.ReportRepository;
import com.eatall.backend.repository.ReviewAnswerRepository;
import com.eatall.backend.repository.ReviewCategoryRepository;
import com.eatall.backend.repository.ReviewPictureRepository;
import com.eatall.backend.repository.ReviewRepository;
import com.eatall.backend.repository.UserBlockRepository;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

/**
 * 회원 탈퇴 전 정리(#212). users 행을 지우기 전에, 그 행을 가리키지만 User 쪽 cascade가 없는 데이터를 정리한다.
 * - 리뷰·마커(지운 마커 포함): 지우지 않고 작성자만 비운다 → 다른 멤버에게 "존재하지 않는 회원입니다"로 보인다.
 * - 문의 채팅: 그 회원이 고객인 방의 읽음 표시·메시지·방을 지우고, 다른 방에 남긴 읽음 표시도 지운다.
 *   다른 방에 보낸 메시지(관리자 계정의 답장)는 남기고 보낸 사람만 비운다.
 * - 신고(#204): 그 회원이 한 신고는 남기고 신고자만 비운다.
 * 지도 참여·초대·받은 알림은 User 쪽 cascade로 users 행과 함께 지워진다(UserService.withdraw).
 * 엔티티 칸·제약은 바꾸지 않는다(리뷰·마커 작성자 칸은 원래 null 허용 매핑).
 *
 * #227 탈퇴 2단계(cleanUp): detachContents 전에
 * - 혼자 쓰던 지도(참여 행이 그 회원 하나뿐, 역할 무관)를 KEEP·DELETE 모두 지운다(MapService.removeMap 재사용).
 * - contents=DELETE면 그 회원의 리뷰(사진·태그·답(#229) 행 포함, 지운 마커 위 포함)를 지우고 사진 파일은 커밋 뒤 지운다.
 *   그 뒤 리뷰가 하나도 남지 않은 그 회원의 마커(지운 마커 포함)를 지운다. 리뷰가 남은 마커는 detachContents가 작성자만 비운다.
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
    private final MapParticipationRepository mapParticipationRepository;
    private final MapRepository mapRepository;
    // MapService → FcmService → UserService → 이 클래스로 순환하므로 지도 삭제 때 꺼내 쓴다
    private final ObjectProvider<MapService> mapServiceProvider;
    private final ReviewPictureRepository reviewPictureRepository;
    private final ReviewCategoryRepository reviewCategoryRepository;
    private final ReviewAnswerRepository reviewAnswerRepository;
    private final FileService fileService;

    /**
     * 탈퇴 정리 전체(#227). 탈퇴 트랜잭션 안에서만 부른다.
     * 순서: 혼자 지도 삭제(+flush) → (DELETE면) 내 리뷰·사진·태그 삭제, 리뷰 없는 내 마커 삭제 → detachContents(남은 것 작성자 비우기·채팅·차단·신고자 비우기)
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cleanUp(Long userId, WithdrawContents contents) {
        // DELETE면 내 리뷰 사진 주소를 행을 지우기 전에(혼자 지도 안 리뷰 포함) 모은다. 파일은 커밋된 뒤에만 지운다(롤백이면 행과 파일 모두 남음)
        List<String> pictureUrls = contents == WithdrawContents.DELETE
                ? reviewPictureRepository.findPictureUrlsByReviewUserId(userId)
                : List.of();

        int soloMaps = deleteSoloMaps(userId);

        if (contents == WithdrawContents.DELETE) {
            int pictures = reviewPictureRepository.deleteAllOfReviewsByUserId(userId);
            int tags = reviewCategoryRepository.deleteAllOfReviewsByUserId(userId);
            // 선택형 답 행(#229)도 리뷰 행보다 먼저 지운다(대량 DELETE라 엔티티 cascade가 안 먹는다)
            int answers = reviewAnswerRepository.deleteAllOfReviewsByUserId(userId);
            int reviews = reviewRepository.deleteAllByUserId(userId);
            int markers = markerRepository.deleteAllByUserIdWithoutReviews(userId);
            deleteReviewPictureFilesAfterCommit(userId, pictureUrls);
            log.info("[UserWithdrawalCleaner - cleanUp] userId: {}, contents=DELETE, 지운 리뷰 {}(사진 행 {}, 태그 행 {}, 답 행 {}), 지운 마커 {}",
                    userId, reviews, pictures, tags, answers, markers);
        }

        detachContents(userId);
        log.info("[UserWithdrawalCleaner - cleanUp] userId: {}, contents={}, 지운 혼자 지도 {}", userId, contents, soloMaps);
    }

    /**
     * 혼자 쓰던 지도를 지운다(기존 지도 삭제와 같은 cascade + 대표 사진 파일 커밋 뒤 삭제).
     * 엔티티 삭제를 바로 flush해, 뒤이은 대량 쿼리·회원 삭제가 지워진 참여·마커·리뷰 행을 다시 보지 않게 한다.
     */
    private int deleteSoloMaps(Long userId) {
        List<Long> soloMapIds = mapParticipationRepository.findSoloMapIdsByUserId(userId);
        if (soloMapIds.isEmpty()) {
            return 0;
        }
        MapService mapService = mapServiceProvider.getObject();
        mapRepository.findAllById(soloMapIds).forEach(mapService::removeMap);
        mapRepository.flush();
        return soloMapIds.size();
    }

    private void deleteReviewPictureFilesAfterCommit(Long userId, List<String> pictureUrls) {
        List<String> urls = pictureUrls.stream()
                .filter(url -> url != null && !url.isBlank())
                .toList();
        if (urls.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            deleteReviewPictureFiles(userId, urls);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (status == STATUS_COMMITTED) {
                    deleteReviewPictureFiles(userId, urls);
                }
            }
        });
    }

    // 파일 하나가 실패해도 나머지는 계속 지운다. 탈퇴는 이미 커밋됐으므로 실패는 WARN 로그만(고아 파일만 남음)
    private void deleteReviewPictureFiles(Long userId, List<String> urls) {
        int deleted = 0;
        for (String url : urls) {
            try {
                if (fileService.deleteFile(url)) {
                    deleted++;
                }
            } catch (RuntimeException e) {
                log.warn("[UserWithdrawalCleaner] 탈퇴 리뷰 사진 파일 삭제 실패 - userId: {}, error: {}", userId, e.getMessage());
            }
        }
        log.info("[UserWithdrawalCleaner] 탈퇴 리뷰 사진 파일 삭제 - userId: {}, 대상 {}, 지움 {}", userId, urls.size(), deleted);
    }

    /**
     * 내 글 개수(#227 GET /api/user/me/content-counts). 탈퇴 때 영향을 받는 수: 내가 쓴 리뷰 전부,
     * 내가 등록한 마커 전부(지운 마커 포함), 나 혼자 참여한 지도 수. COUNT 쿼리 3번.
     */
    @Transactional(readOnly = true)
    public UserResponseDTO.ContentCounts countContents(Long userId) {
        return UserResponseDTO.ContentCounts.builder()
                .reviewCount(reviewRepository.countAllByUserId(userId))
                .markerCount(markerRepository.countAllByUserId(userId))
                .soloMapCount(mapParticipationRepository.countSoloMapsByUserId(userId))
                .build();
    }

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
