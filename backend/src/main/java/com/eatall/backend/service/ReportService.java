package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.ReportExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.domain.dto.projection.ReviewWithParticipationDto;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.ReportReason;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.ReportRepository;
import com.eatall.backend.repository.ReviewRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.reportdto.ReportRequestDTO;
import com.eatall.backend.web.dto.reportdto.ReportResponseDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;

/**
 * 신고하기 (#204, 설계 §2-1). 로그인 사용자가 리뷰·마커·지도·사용자를 신고한다. 신고 알림(FCM)은 보내지 않는다.
 * 검사 순서: 없는 종류·이유 REPORT400-1 → 대상 없음·볼 수 없음 REPORT404-1 → 내 것 REPORT400-2 → 중복 처리.
 * 중복(PL 결정 D1): 같은 대상을 이미 신고해 처리 대기 중이면 성공 + 같은 reportId + alreadyReported true(이번 이유·덧붙임은 버림).
 * 처리된(RESOLVED·DISMISSED) 신고를 다시 하면 같은 행을 PENDING으로 되살린다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReportService {

    /** 스냅숏에 담는 리뷰 본문 최대 글자 수(TEXT 칸 64KB를 넘지 않게) */
    static final int SNAPSHOT_CONTENT_MAX = 5000;

    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final ReviewRepository reviewRepository;
    private final MarkerRepository markerRepository;
    private final MapRepository mapRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final ObjectMapper objectMapper;

    @Transactional
    public ReportResponseDTO.Create report(Long reporterId, ReportRequestDTO.Create request) {
        User reporter = userRepository.findById(reporterId)
                .orElseThrow(() -> new UserExceptionHandler(ErrorStatus.USER_NOT_EXISTS));

        ReportTargetType targetType = ReportTargetType.from(request.getTargetType())
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_INVALID_VALUE));
        ReportReason reason = ReportReason.from(request.getReason())
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_INVALID_VALUE));
        Long targetId = request.getTargetId();
        String detail = blankToNull(request.getDetail());

        Target target = findTarget(targetType, targetId, reporterId);
        if (target.mine()) {
            throw new ReportExceptionHandler(ErrorStatus.REPORT_SELF);
        }
        String snapshot = toJson(target.snapshot());
        LocalDateTime now = LocalDateTime.now();

        Report existing = reportRepository.findByReporterIdAndTargetTypeAndTargetId(reporterId, targetType, targetId)
                .orElse(null);
        if (existing != null && existing.isPending()) {
            log.info("[ReportService - report] 이미 처리 대기 중인 신고: reportId {}, 신고자 {}", existing.getId(), reporterId);
            return toCreate(existing, true);
        }
        if (existing != null) {
            ReportStatus before = existing.getStatus();
            existing.revive(reason, detail, target.ownerId(), snapshot, now);
            log.info("[ReportService - report] 처리된 신고({})를 다시 신고해 되살림: reportId {}, 신고자 {}", before, existing.getId(), reporterId);
            return toCreate(existing, false);
        }

        Report saved = reportRepository.save(Report.builder()
                .reporter(reporter)
                .targetType(targetType)
                .targetId(targetId)
                .targetUserId(target.ownerId())
                .reason(reason)
                .detail(detail)
                .targetSnapshot(snapshot)
                .status(ReportStatus.PENDING)
                .reportedAt(now)
                .build());
        log.info("[ReportService - report] 신고 저장: reportId {}, 신고자 {}, 대상 {} {}, 이유 {}",
                saved.getId(), reporterId, targetType, targetId, reason);
        return toCreate(saved, false);
    }

    // ---- 대상 찾기 ----

    /** 신고 대상의 주인(작성자·만든 사람·소유자·본인)과 스냅숏. mine = 신고자 자신의 것 */
    private record Target(Long ownerId, boolean mine, java.util.Map<String, Object> snapshot) {
    }

    private Target findTarget(ReportTargetType type, Long targetId, Long reporterId) {
        return switch (type) {
            case REVIEW -> reviewTarget(targetId, reporterId);
            case MARKER -> markerTarget(targetId, reporterId);
            case MAP -> mapTarget(targetId, reporterId);
            case USER -> userTarget(targetId, reporterId);
        };
    }

    /** 리뷰: 내가 지금 그 지도 참여자가 아니면 없음과 같다(존재 여부 노출 방지) */
    private Target reviewTarget(Long reviewId, Long reporterId) {
        ReviewWithParticipationDto found = reviewRepository.findByIdWithUserParticipation(reviewId, reporterId)
                .filter(result -> result.getParticipation() != null)
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_TARGET_NOT_FOUND));
        Review review = found.getReview();
        User author = review.getUser();
        Marker marker = review.getMarker();

        java.util.Map<String, Object> snapshot = new LinkedHashMap<>();
        String content = review.getContent();
        boolean truncated = content != null && content.length() > SNAPSHOT_CONTENT_MAX;
        snapshot.put("content", truncated ? content.substring(0, SNAPSHOT_CONTENT_MAX) : content);
        if (truncated) {
            snapshot.put("contentTruncated", true);
        }
        snapshot.put("imageUrls", review.getPictures().stream().map(ReviewPicture::getPicture).toList());
        snapshot.put("liked", review.getLiked());
        snapshot.put("disliked", review.getDisliked());
        snapshot.put("markerId", marker == null ? null : marker.getId());
        snapshot.put("markerName", marker == null ? null : marker.getName());
        snapshot.put("mapId", marker == null || marker.getMap() == null ? null : marker.getMap().getId());
        snapshot.put("authorId", author == null ? null : author.getId());
        snapshot.put("authorNickname", author == null ? null : author.getNickname());

        Long authorId = author == null ? null : author.getId();
        return new Target(authorId, Objects.equals(authorId, reporterId), snapshot);
    }

    /** 마커: 지운(soft delete) 마커와 내가 참여하지 않은 지도의 마커는 없음과 같다 */
    private Target markerTarget(Long markerId, Long reporterId) {
        MarkerWithParticipationDto found = markerRepository.findActiveByIdWithUserParticipation(markerId, reporterId)
                .filter(result -> result.getParticipation() != null)
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_TARGET_NOT_FOUND));
        Marker marker = found.getMarker();
        User creator = marker.getUser();

        java.util.Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("name", marker.getName());
        snapshot.put("roadAddress", marker.getRoadAddress());
        snapshot.put("foodCategory", marker.getFoodCategory() == null ? null : marker.getFoodCategory().name());
        snapshot.put("mapId", marker.getMap() == null ? null : marker.getMap().getId());
        snapshot.put("creatorId", creator == null ? null : creator.getId());
        snapshot.put("creatorNickname", creator == null ? null : creator.getNickname());

        Long creatorId = creator == null ? null : creator.getId();
        return new Target(creatorId, Objects.equals(creatorId, reporterId), snapshot);
    }

    /** 지도: 남의 지도 목록으로 누구나 보므로 참여 여부를 보지 않는다. 내가 OWNER면 내 것 */
    private Target mapTarget(Long mapId, Long reporterId) {
        Map map = mapRepository.findById(mapId)
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_TARGET_NOT_FOUND));
        List<MapParticipation> owners = mapParticipationRepository.findAllWithUserByMapIdInAndRole(List.of(mapId), MapRole.OWNER);
        User owner = owners.isEmpty() ? null : owners.get(0).getUser();
        boolean mine = owners.stream().anyMatch(p -> p.getUser().getId().equals(reporterId));

        java.util.Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("title", map.getTitle());
        snapshot.put("description", map.getDescription());
        snapshot.put("thumbnailUrl", map.getThumbnailUrl());
        snapshot.put("ownerId", owner == null ? null : owner.getId());
        snapshot.put("ownerNickname", owner == null ? null : owner.getNickname());

        return new Target(owner == null ? null : owner.getId(), mine, snapshot);
    }

    private Target userTarget(Long userId, Long reporterId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ReportExceptionHandler(ErrorStatus.REPORT_TARGET_NOT_FOUND));

        java.util.Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("nickname", user.getNickname());
        snapshot.put("profileImageUrl", user.getProfileImage());
        snapshot.put("customImageType", user.getCustomImageType() == null ? null : user.getCustomImageType().name());

        return new Target(user.getId(), user.getId().equals(reporterId), snapshot);
    }

    // ---- 도우미 ----

    private String toJson(java.util.Map<String, Object> snapshot) {
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("신고 스냅숏을 JSON으로 바꾸지 못했습니다.", e);
        }
    }

    private static String blankToNull(String text) {
        if (text == null) {
            return null;
        }
        String stripped = text.strip();
        return stripped.isEmpty() ? null : stripped;
    }

    private static ReportResponseDTO.Create toCreate(Report report, boolean alreadyReported) {
        return ReportResponseDTO.Create.builder()
                .reportId(report.getId())
                .alreadyReported(alreadyReported)
                .reportedAt(report.getReportedAt())
                .build();
    }
}
