package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
                .createUserId(marker.getUser().getId())
                .createdAt(marker.getCreatedAt())
                .build();
    }

    public static MarkerResponseDTO.Info toInfoDTO(Marker marker) {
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
                .createUserId(marker.getUser().getId())
                .createUserName(marker.getUser().getNickname())
                .reviewCount(reviewCount)
                .totalLikeCount(totalLikeCount)
                .totalDislikeCount(totalDislikeCount)
                .createdAt(marker.getCreatedAt())
                .updatedAt(marker.getUpdatedAt())
                .build();
    }

    public static List<MarkerResponseDTO.Info> toInfoDTOList(List<Marker> markers) {
        return markers.stream()
                .map(MarkerConverter::toInfoDTO)
                .collect(Collectors.toList());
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

    // 삭제된 마커 정보 변환
    public static MarkerResponseDTO.DeletedInfo toDeletedInfoDTO(Marker marker) {
        return MarkerResponseDTO.DeletedInfo.builder()
                .markerId(marker.getId())
                .markerName(marker.getName())
                .roadAddress(marker.getRoadAddress())
                .deletedAt(marker.getDeletedAt())
                .restorableUntil(marker.getDeletedAt().plusDays(30))
                .build();
    }

    // 삭제된 마커 정보 리스트 변환
    public static List<MarkerResponseDTO.DeletedInfo> toDeletedInfoDTOList(List<Marker> markers) {
        return markers.stream()
                .map(MarkerConverter::toDeletedInfoDTO)
                .collect(Collectors.toList());
    }

    // 네이버 카테고리 -> FoodType 변환을 위한 키워드 매핑
    // DDD 원칙을 지키기 위해 MarkerConverter 안에 넣음
    private static final Map<FoodType, List<String>> CATEGORY_KEYWORDS;

    static {
        CATEGORY_KEYWORDS = new HashMap<>();
        CATEGORY_KEYWORDS.put(FoodType.KOREAN, Arrays.asList("한식", "korean", "한정식", "백반", "국밥", "찌개"));
        CATEGORY_KEYWORDS.put(FoodType.CHINESE, Arrays.asList("중식", "chinese", "짜장면", "짬뽕", "탕수육", "중국요리"));
        CATEGORY_KEYWORDS.put(FoodType.JAPANESE, Arrays.asList("일식", "japanese", "초밥", "라멘", "우동", "돈카츠", "사시미"));
        CATEGORY_KEYWORDS.put(FoodType.WESTERN, Arrays.asList("양식", "western", "스테이크", "파스타", "리조또", "이탈리안"));
        CATEGORY_KEYWORDS.put(FoodType.FAST_FOOD, Arrays.asList("치킨", "chicken", "햄버거", "burger", "피자", "pizza", "패스트푸드", "fast"));
        CATEGORY_KEYWORDS.put(FoodType.BUNSIK, Arrays.asList("분식", "김밥", "떡볶이", "순대", "튀김", "어묵", "라면", "만두"));
        CATEGORY_KEYWORDS.put(FoodType.BBQ, Arrays.asList("구이", "삼겹살", "갈비", "bbq", "고기", "바베큐", "불고기", "소갈비"));
        CATEGORY_KEYWORDS.put(FoodType.SEAFOOD, Arrays.asList("회", "해산물", "초밥", "스시", "수산물", "생선", "횟집", "조개"));
        CATEGORY_KEYWORDS.put(FoodType.FUSION, Arrays.asList("퓨전", "fusion", "아시안", "이탈리안", "멕시칸", "태국", "베트남", "인도"));
        CATEGORY_KEYWORDS.put(FoodType.CAFE, Arrays.asList("카페", "cafe", "dessert", "coffee", "커피", "디저트", "베이커리카페"));
        CATEGORY_KEYWORDS.put(FoodType.BAKERY, Arrays.asList("빵", "베이커리", "bakery", "제과", "도넛", "케이크", "페스츄리"));
    }

    public static FoodType convertToFoodType(String naverCategory) {
        if (naverCategory == null || naverCategory.trim().isEmpty()) {
            return FoodType.ETC;
        }

        String normalizedCategory = naverCategory.toLowerCase().trim();

        return CATEGORY_KEYWORDS.entrySet().stream()
                .filter(entry -> containsAnyKeyword(normalizedCategory, entry.getValue()))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(FoodType.ETC);
    }

    // 카테고리 문자열이 키워드 리스트 중 하나라도 포함되는지 확인
    private static boolean containsAnyKeyword(String category, List<String> keywords) {
        return keywords.stream().anyMatch(category::contains);
    }
}
