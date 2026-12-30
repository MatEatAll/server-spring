package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.ReportExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ReportAction;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.ReportRepository;
import com.eatall.backend.repository.ReviewRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.reportdto.ReportRequestDTO;
import com.eatall.backend.web.dto.reportdto.ReportResponseDTO;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 관리자 신고 목록·처리 (#204, 설계 §2-4·§2-5, 안 M1).
 * /api/admin/** 는 Security에서 로그인만 확인하므로, 모든 공개 메서드는 맨 앞에서 validateAdmin()을 부른다(DB 역할 ROLE_ADMIN, 아니면 REPORT403-1).
 * 내리기는 기존 삭제 로직을 재사용한다: 리뷰 = ReviewService.deleteReviewWithFiles, 마커 = 하드 삭제(그 마커 리뷰 cascade, 사진 파일 커밋 뒤 삭제),
 * 지도 = MapService.hideMapByModerator(제목·설명·사진만 가림), 사용자 = UserService.resetProfileImageByModerator(프로필 사진만 기본 그림).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AdminReportService {

    static final int DEFAULT_PAGE_SIZE = 20;
    static final int MAX_PAGE_SIZE = 100;
    private static final String STATUS_ALL = "ALL";
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("reportedAt"), Sort.Order.desc("id"));
    private static final TypeReference<java.util.Map<String, Object>> SNAPSHOT_TYPE = new TypeReference<>() {
    };

    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;
    private final MarkerRepository markerRepository;
    private final MapRepository mapRepository;
    private final ReviewService reviewService;
    private final MapService mapService;
    private final UserService userService;
    private final ObjectMapper objectMapper;

    // ===== 목록 =====

    /**
     * 신고 목록. status 없음 = PENDING, ALL = 전체, 그 밖은 RESOLVED·DISMISSED. targetType 없음 = 전체. 없는 값은 REPORT400-1.
     * 정렬 신고 시각 최신순(같으면 id 내림차순). page 음수는 0, size는 1~100(없으면 20).
     * 쿼리: 목록 1(+개수 1) + 대상별 대기 수 1 + 대상 존재 확인 종류별 최대 4. 페이지 크기와 관계없이 고정.
     */
    @Transactional(readOnly = true)
    public ReportResponseDTO.AdminReportList getReports(String statusText, String targetTypeText, Integer page, Integer size) {
        validateAdmin();
        ReportStatus status = parseStatusFilter(statusText);
        ReportTargetType targetType = isBlank(targetTypeText) ? null
                : ReportTargetType.from(targetTypeText).orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_INVALID_VALUE));
        int safePage = page == null ? 0 : Math.max(page, 0);
        int safeSize = size == null ? DEFAULT_PAGE_SIZE : Math.max(1, Math.min(size, MAX_PAGE_SIZE));

        Page<Report> reports = reportRepository.search(status, targetType, PageRequest.of(safePage, safeSize, NEWEST_FIRST));
        List<Report> content = reports.getContent();

        java.util.Map<TargetKey, Long> pendingCounts = pendingCounts(content);
        Set<TargetKey> existing = existingTargets(content);

        List<ReportResponseDTO.AdminReport> items = content.stream()
                .map(report -> {
                    TargetKey key = TargetKey.of(report);
                    return toAdminReport(report, existing.contains(key), pendingCounts.getOrDefault(key, 0L));
                })
                .toList();

        return ReportResponseDTO.AdminReportList.builder()
                .reports(items)
                .page(safePage)
                .size(safeSize)
                .totalElements(reports.getTotalElements())
                .totalPages(reports.getTotalPages())
                .hasNext(reports.hasNext())
                .build();
    }

    // ===== 처리 =====

    /**
     * 신고 처리. 검사 순서: 관리자 아님 REPORT403-1 → 없는 조치 REPORT400-1 → 없는 신고 REPORT404-2 → 이미 처리됨 REPORT400-4
     * → 이 대상에 쓸 수 없는 조치 REPORT400-5. 대상이 이미 없으면 내리기 없이 닫는다(targetFound false).
     * 처리하면 같은 대상의 대기 신고를 모두 같은 결과로 닫는다. 사진 파일은 DB 커밋 뒤에 지운다.
     */
    public ReportResponseDTO.Resolve resolve(Long reportId, ReportRequestDTO.Resolve request) {
        Long adminId = validateAdmin();
        ReportAction action = ReportAction.from(request.getAction())
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_INVALID_VALUE));
        Report report = reportRepository.findByIdForUpdate(reportId)
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_NOT_FOUND));
        if (!report.isPending()) {
            throw new ReportExceptionHandler(ErrorStatus.REPORT_ALREADY_PROCESSED);
        }
        ReportTargetType targetType = report.getTargetType();
        if (!action.isAllowedFor(targetType)) {
            throw new ReportExceptionHandler(ErrorStatus.REPORT_ACTION_NOT_ALLOWED);
        }

        TakedownResult result = switch (action) {
            case DISMISS -> new TakedownResult(targetExists(targetType, report.getTargetId()), null);
            case REMOVE -> remove(targetType, report.getTargetId());
            case REMOVE_PICTURES -> removePictures(targetType, report.getTargetId(), request.getPictureUrls());
        };

        ReportStatus closedStatus = action == ReportAction.DISMISS ? ReportStatus.DISMISSED : ReportStatus.RESOLVED;
        String memo = blankToNull(request.getMemo());
        LocalDateTime now = LocalDateTime.now();
        List<Report> pending = reportRepository.findAllByTargetTypeAndTargetIdAndStatus(
                targetType, report.getTargetId(), ReportStatus.PENDING);
        pending.forEach(r -> r.close(closedStatus, action, adminId, memo, now));

        log.info("[AdminReportService - resolve] 관리자 {}가 신고 {} 처리: 대상 {} {}, 조치 {}, 대상 있음 {}, 함께 닫은 신고 {}",
                adminId, reportId, targetType, report.getTargetId(), action, result.targetFound(), pending.size());

        return ReportResponseDTO.Resolve.builder()
                .reportId(reportId)
                .status(closedStatus)
                .action(action)
                .closedReportCount(pending.size())
                .targetFound(result.targetFound())
                .removedPictureCount(result.removedPictureCount())
                .build();
    }

    private record TakedownResult(boolean targetFound, Integer removedPictureCount) {
    }

    private TakedownResult remove(ReportTargetType type, Long targetId) {
        switch (type) {
            case REVIEW -> {
                Review review = reviewRepository.findById(targetId).orElse(null);
                if (review == null) {
                    return new TakedownResult(false, null);
                }
                reviewService.deleteReviewWithFiles(review);
                return new TakedownResult(true, null);
            }
            case MARKER -> {
                Marker marker = markerRepository.findById(targetId).orElse(null);
                if (marker == null) {
                    return new TakedownResult(false, null);
                }
                removeMarker(marker);
                return new TakedownResult(true, null);
            }
            case MAP -> {
                Map map = mapRepository.findById(targetId).orElse(null);
                if (map == null) {
                    return new TakedownResult(false, null);
                }
                mapService.hideMapByModerator(map);
                return new TakedownResult(true, null);
            }
            default -> throw new ReportExceptionHandler(ErrorStatus.REPORT_ACTION_NOT_ALLOWED);
        }
    }

    private TakedownResult removePictures(ReportTargetType type, Long targetId, List<String> pictureUrls) {
        switch (type) {
            case REVIEW -> {
                Review review = reviewRepository.findById(targetId).orElse(null);
                if (review == null) {
                    return new TakedownResult(false, 0);
                }
                return new TakedownResult(true, reviewService.removePicturesByModerator(review, pictureUrls));
            }
            case MAP -> {
                Map map = mapRepository.findById(targetId).orElse(null);
                if (map == null) {
                    return new TakedownResult(false, 0);
                }
                return new TakedownResult(true, mapService.clearThumbnailByModerator(map) ? 1 : 0);
            }
            case USER -> {
                User user = userRepository.findById(targetId).orElse(null);
                if (user == null) {
                    return new TakedownResult(false, 0);
                }
                return new TakedownResult(true, userService.resetProfileImageByModerator(user) ? 1 : 0);
            }
            default -> throw new ReportExceptionHandler(ErrorStatus.REPORT_ACTION_NOT_ALLOWED);
        }
    }

    /**
     * 마커 내리기(안 M1): 지운(soft delete) 마커여도 하드 삭제한다(ALL 멤버가 복구하지 못하게).
     * 기존 마커 하드 삭제(MarkerService.deleteMarker, 리뷰 0개일 때)와 같이 markerRepository.delete를 쓰고,
     * 그 마커의 리뷰(다른 멤버 것 포함)·태그·사진 행은 cascade로 함께 지워진다. 사진 파일은 커밋 뒤 지운다.
     */
    private void removeMarker(Marker marker) {
        List<String> pictureUrls = new ArrayList<>();
        for (Review review : marker.getReviews()) {
            for (ReviewPicture picture : review.getPictures()) {
                pictureUrls.add(picture.getPicture());
            }
        }
        // 지도의 마커 목록이 이미 읽혀 있으면 거기서도 빼야 flush 때 다시 저장되지 않는다
        Map map = marker.getMap();
        if (map != null && Hibernate.isInitialized(map.getMarkers())) {
            map.getMarkers().remove(marker);
        }
        markerRepository.delete(marker);
        reviewService.deletePictureFilesAfterCommit(pictureUrls);
        log.info("[AdminReportService - removeMarker] 마커(ID: {}) 하드 삭제, 리뷰 {} 개·사진 {} 개 함께 삭제",
                marker.getId(), marker.getReviews().size(), pictureUrls.size());
    }

    // ===== 도우미 =====

    /** 관리자 확인(DB 역할). 토큰 권한이 ROLE_ADMIN이어도 DB 역할이 USER면 거절. 관리자 id를 돌려준다 */
    private Long validateAdmin() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        boolean admin = userRepository.findById(userId)
                .map(user -> RoleType.ROLE_ADMIN.equals(user.getRoleName()))
                .orElse(false);
        if (!admin) {
            throw new ReportExceptionHandler(ErrorStatus.REPORT_ADMIN_ONLY);
        }
        return userId;
    }

    private static ReportStatus parseStatusFilter(String text) {
        if (isBlank(text)) {
            return ReportStatus.PENDING;
        }
        if (STATUS_ALL.equalsIgnoreCase(text.strip())) {
            return null;
        }
        return ReportStatus.from(text).orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_INVALID_VALUE));
    }

    private record TargetKey(ReportTargetType type, Long id) {
        static TargetKey of(Report report) {
            return new TargetKey(report.getTargetType(), report.getTargetId());
        }
    }

    private java.util.Map<TargetKey, Long> pendingCounts(List<Report> reports) {
        if (reports.isEmpty()) {
            return java.util.Map.of();
        }
        Set<Long> ids = reports.stream().map(Report::getTargetId).collect(Collectors.toSet());
        java.util.Map<TargetKey, Long> counts = new HashMap<>();
        for (Object[] row : reportRepository.countByStatusGroupByTarget(ReportStatus.PENDING, ids)) {
            counts.put(new TargetKey((ReportTargetType) row[0], (Long) row[1]), ((Number) row[2]).longValue());
        }
        return counts;
    }

    private Set<TargetKey> existingTargets(List<Report> reports) {
        EnumMap<ReportTargetType, Set<Long>> idsByType = new EnumMap<>(ReportTargetType.class);
        for (Report report : reports) {
            idsByType.computeIfAbsent(report.getTargetType(), t -> new HashSet<>()).add(report.getTargetId());
        }
        Set<TargetKey> existing = new HashSet<>();
        idsByType.forEach((type, ids) -> existingIds(type, ids).forEach(id -> existing.add(new TargetKey(type, id))));
        return existing;
    }

    private List<Long> existingIds(ReportTargetType type, Set<Long> ids) {
        return switch (type) {
            case REVIEW -> reportRepository.findExistingReviewIds(ids);
            case MARKER -> reportRepository.findExistingMarkerIds(ids);
            case MAP -> reportRepository.findExistingMapIds(ids);
            case USER -> reportRepository.findExistingUserIds(ids);
        };
    }

    private boolean targetExists(ReportTargetType type, Long id) {
        return !existingIds(type, Set.of(id)).isEmpty();
    }

    private ReportResponseDTO.AdminReport toAdminReport(Report report, boolean targetExists, long pendingCount) {
        User reporter = report.getReporter();
        return ReportResponseDTO.AdminReport.builder()
                .reportId(report.getId())
                .targetType(report.getTargetType())
                .targetId(report.getTargetId())
                .reason(report.getReason())
                .detail(report.getDetail())
                .status(report.getStatus())
                .reporterId(reporter == null ? null : reporter.getId())
                .reporterNickname(reporter == null ? UserConstant.WITHDRAWN_USER_NICKNAME : reporter.getNickname())
                .reportedAt(report.getReportedAt())
                .targetUserId(report.getTargetUserId())
                .targetSnapshot(readSnapshot(report))
                .targetExists(targetExists)
                .pendingReportCountForTarget(pendingCount)
                .action(report.getAction())
                .adminMemo(report.getAdminMemo())
                .processedBy(report.getProcessedBy())
                .processedAt(report.getProcessedAt())
                .build();
    }

    private java.util.Map<String, Object> readSnapshot(Report report) {
        if (report.getTargetSnapshot() == null) {
            return null;
        }
        try {
            return objectMapper.readValue(report.getTargetSnapshot(), SNAPSHOT_TYPE);
        } catch (Exception e) {
            // 저장한 값은 늘 이 서버가 만든 JSON이라 실패하지 않는다. 혹시 깨졌으면 목록 전체를 막지 않고 원문만 담는다
            log.warn("[AdminReportService - readSnapshot] 스냅숏 JSON 읽기 실패 reportId={}", report.getId());
            return java.util.Map.of("raw", report.getTargetSnapshot());
        }
    }

    private static boolean isBlank(String text) {
        return text == null || text.isBlank();
    }

    private static String blankToNull(String text) {
        if (text == null) {
            return null;
        }
        String stripped = text.strip();
        return stripped.isEmpty() ? null : stripped;
    }
}
