package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.constant.UserConstant;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public class MarkerConverter {
    public static MarkerResponseDTO.Create toCreateDTO(Marker marker) {
        return MarkerResponseDTO.Create.builder()
                .markerId(marker.getId())
                .mapId(marker.getMap().getId())
                .name(marker.getName())
                .foodCategory(marker.getFoodCategory())
                .roadAddress(marker.getRoadAddress())
                .mapX(marker.getMapX())
                .mapY(marker.getMapY())
                .createUserId(marker.getUser() != null ? marker.getUser().getId() : null)
                .createdAt(marker.getCreatedAt())
                .build();
    }

    public static MarkerResponseDTO.Info toInfoDTO(Marker marker) {
        return toInfoDTO(marker, Set.of());
    }

    /**
     * 마커 응답 변환 (#204). 만든 사람이 조회자가 차단한 사용자(blockedUserIds)면 createUserName을 '차단한 사용자'로 가린다.
     * createUserId와 리뷰 수·좋아요·싫어요 수는 그대로다(PL 결정 5).
     */
    public static MarkerResponseDTO.Info toInfoDTO(Marker marker, Set<Long> blockedUserIds) {
        List<Review> reviews = marker.getReviews(); // Review 엔티티에 대한 getter가 있다고 가정
        long reviewCount = reviews.size();

        long totalLikeCount = reviews.stream()
                .filter(Review::getLiked)
                .count();

        long totalDislikeCount = reviews.stream()
                .filter(Review::getDisliked)
                .count();

        return MarkerResponseDTO.Info.builder()
                .markerId(marker.getId())
                .mapId(marker.getMap().getId())
                .mapTitle(marker.getMap().getTitle())
                .name(marker.getName())
                .foodCategory(marker.getFoodCategory())
                .roadAddress(marker.getRoadAddress())
                .mapX(marker.getMapX())
                .mapY(marker.getMapY())
                .createUserId(marker.getUser() != null ? marker.getUser().getId() : null)
                .createUserName(createUserNameOf(marker, blockedUserIds))
                .reviewCount(reviewCount)
                .totalLikeCount(totalLikeCount)
                .totalDislikeCount(totalDislikeCount)
                .createdAt(marker.getCreatedAt())
                .updatedAt(marker.getUpdatedAt())
                .build();
    }

    public static List<MarkerResponseDTO.Info> toInfoDTOList(List<Marker> markers) {
        return toInfoDTOList(markers, Set.of());
    }

    public static List<MarkerResponseDTO.Info> toInfoDTOList(List<Marker> markers, Set<Long> blockedUserIds) {
        return markers.stream()
                .map(marker -> toInfoDTO(marker, blockedUserIds))
                .collect(Collectors.toList());
    }

    // 만든 사람 표시 이름: 탈퇴(user null) → '존재하지 않는 회원입니다', 조회자가 차단한 사람 → '차단한 사용자'(#204), 그 밖 → 닉네임
    private static String createUserNameOf(Marker marker, Set<Long> blockedUserIds) {
        if (marker.getUser() == null) {
            return UserConstant.WITHDRAWN_USER_NICKNAME;
        }
        if (blockedUserIds.contains(marker.getUser().getId())) {
            return UserConstant.BLOCKED_USER_NICKNAME;
        }
        return marker.getUser().getNickname();
    }

    // 소프트 삭제 응답 변환
    public static MarkerResponseDTO.Delete toSoftDeleteDTO(Marker marker, long reviewCount) {
        return MarkerResponseDTO.Delete.builder()
                .markerId(marker.getId())
                .deletionType("SOFT_DELETE")
                .message("마커가 임시 삭제되었습니다. 30일 내 복구 가능합니다.")
                .reviewCount(reviewCount)
                .restorableUntil(marker.getDeletedAt().plusDays(30))
                .build();
    }

    // 하드 삭제 응답 변환
    public static MarkerResponseDTO.Delete toHardDeleteDTO(Long markerId) {
        return MarkerResponseDTO.Delete.builder()
                .markerId(markerId)
                .deletionType("HARD_DELETE")
                .message("마커가 완전히 삭제되었습니다.")
                .reviewCount(0L)
                .build();
    }

    // 복구 응답 변환
    public static MarkerResponseDTO.Restore toRestoreDTO(Marker marker) {
        return MarkerResponseDTO.Restore.builder()
                .markerId(marker.getId())
                .markerName(marker.getName())
                .restoredAt(LocalDateTime.now())
                .message("마커가 성공적으로 복구되었습니다.")
                .build();
    }

    // 삭제된 마커 정보 변환 (reviewCount: 지금 남아 있는 리뷰 수, deletionReason: 저장하지 않으므로 null)
    public static MarkerResponseDTO.DeletedInfo toDeletedInfoDTO(Marker marker, long reviewCount) {
        com.eatall.backend.domain.entity.Map map = marker.getMap();
        return MarkerResponseDTO.DeletedInfo.builder()
                .markerId(marker.getId())
                .markerName(marker.getName())
                .roadAddress(marker.getRoadAddress())
                .deletedAt(marker.getDeletedAt())
                .restorableUntil(marker.getDeletedAt().plusDays(30))
                .reviewCount(reviewCount)
                .mapId(map != null ? map.getId() : null)
                .mapTitle(map != null ? map.getTitle() : null)
                .foodCategory(marker.getFoodCategory())
                .build();
    }

    // 삭제된 마커 정보 리스트 변환 (reviewCounts에 없는 마커는 리뷰 0개)
    public static List<MarkerResponseDTO.DeletedInfo> toDeletedInfoDTOList(List<Marker> markers,
                                                                          Map<Long, Long> reviewCounts) {
        return markers.stream()
                .map(marker -> toDeletedInfoDTO(marker, reviewCounts.getOrDefault(marker.getId(), 0L)))
                .collect(Collectors.toList());
    }
}
