package com.eatall.backend.util;

import com.eatall.backend.domain.enums.FoodType;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.*;
import java.util.stream.Collectors;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class FoodCategoryMapper {
    private static final Map<FoodType, List<String>> KEYWORD_MAP;
    private static final Map<String, FoodType> REVERSE_CATEGORY_MAP = new HashMap<>();

    static {
        Map<FoodType, List<String>> map = new EnumMap<>(FoodType.class);

        map.put(FoodType.KOREAN, List.of("한식", "한정식", "국밥", "찌개,전골", "냉면", "칼국수,만두", "죽", "백반,가정식", "국수", "족발,보쌈", "감자탕", "찜닭", "닭요리", "두부요리", "막국수", "순대,순댓국", "생선구이", "향토음식", "닭갈비", "백숙,삼계탕", "전,빈대떡"));
        map.put(FoodType.JAPANESE, List.of("일식", "일식당", "일본식라면", "우동,소바", "돈가스", "덮밥", "초밥,롤"));
        map.put(FoodType.CHINESE, List.of("중식", "중식당", "마라탕", "양꼬치", "딤섬,중식만두"));
        map.put(FoodType.WESTERN, List.of("양식", "리조또", "이탈리아음식", "스파게티,파스타전문", "햄버거", "피자", "스테이크,립", "멕시코,남미음식"));
        map.put(FoodType.CHICKEN, List.of("치킨,닭강정"));
        map.put(FoodType.BUNSIK, List.of("김밥", "떡볶이", "라면", "만두", "종합분식"));
        map.put(FoodType.BBQ, List.of("곱창,막창,양", "돼지고기구이", "소고기구이", "육류,고기요리"));
        map.put(FoodType.SEAFOOD, List.of("생선회", "해물,생선요리", "조개요리", "오징어요리", "대게요리", "게요리"));
        map.put(FoodType.ASIAN, List.of("아시아음식", "태국음식", "베트남음식", "인도음식"));
        map.put(FoodType.CAFE, List.of("카페", "카페,디저트", "베이커리", "아이스크림", "도넛", "호두과자", "와플", "크레페", "빙수", "브런치", "브런치카페"));
        map.put(FoodType.SALAD, List.of("다이어트,샐러드"));
        map.put(FoodType.DRINKS, List.of("요리주점", "와인", "바(BAR)", "이자카야", "오뎅,꼬치", "포장마차", "맥주,호프"));

        KEYWORD_MAP = Collections.unmodifiableMap(map);

        // 역방향 조회 맵 생성
        for (Map.Entry<FoodType, List<String>> entry : KEYWORD_MAP.entrySet()) {
            FoodType foodType = entry.getKey();
            for (String keyword : entry.getValue()) {
                REVERSE_CATEGORY_MAP.put(keyword, foodType);
            }
        }
    }

    public static FoodType convertToFoodType(String naverCategory) {
        if (naverCategory == null || naverCategory.isBlank()) {
            return FoodType.ETC;
        }

        String key = naverCategory.contains(">") ? naverCategory.substring(naverCategory.lastIndexOf('>') + 1) : naverCategory;

        return REVERSE_CATEGORY_MAP.getOrDefault(key, FoodType.ETC);
    }

    public static List<String> convertToHashTagList(String naverCategory) {
        if (naverCategory == null || naverCategory.isBlank()) {
            return Collections.emptyList();
        }
//        return Arrays.stream(naverCategory.split(">")).collect(Collectors.toList());

        return Arrays.stream(naverCategory.split(">"))
                .flatMap(part -> Arrays.stream(part.split(",")))
                .map(String::trim)
                .collect(Collectors.toList());
    }

}
