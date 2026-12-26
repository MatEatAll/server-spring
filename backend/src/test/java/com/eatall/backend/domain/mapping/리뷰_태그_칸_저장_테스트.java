package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.enums.ReviewTag;
import com.eatall.backend.repository.ReviewCategoryRepository;
import com.eatall.backend.repository.ReviewRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #133 2차: review_category.tag 칸이 DB enum 칸이면 ReviewTag에 값을 더할 때마다
 * 운영 MySQL이 새 값을 거절한다(SQL Error 1265, Data truncated for column 'tag').
 * 테스트 DB(H2, create-drop)에서 칸이 글자 칸(varchar 50)으로 만들어지는지와
 * 14개 태그 이름이 그대로 저장·조회되는지 확인한다.
 */
@SpringBootTest(properties = {
        "file.review-upload.path=${user.dir}/uploads/test-images",
        "file.review-upload.base-url=/api/reviews/images",
        "file.profile-upload.path=${user.dir}/uploads/test-profiles",
        "file.profile-upload.base-url=/api/users/profile-images",
        "file.review-upload.allowed-extensions=jpg,jpeg,png,gif,webp",
        "file.review-upload.max-file-size=10485760"
})
@Transactional
@DisplayName("리뷰 태그 칸 저장 (#133)")
class 리뷰_태그_칸_저장_테스트 {

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private ReviewRepository reviewRepository;
    @Autowired
    private ReviewCategoryRepository reviewCategoryRepository;

    @Test
    @DisplayName("테스트 DB의 review_category.tag 칸은 enum이 아니라 글자 칸(varchar 50)이다")
    void 태그_칸은_글자_칸() {
        Map<String, Object> column = jdbcTemplate.queryForMap(
                "SELECT DATA_TYPE, CHARACTER_MAXIMUM_LENGTH FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE UPPER(TABLE_NAME) = 'REVIEW_CATEGORY' AND UPPER(COLUMN_NAME) = 'TAG'");

        assertThat(String.valueOf(column.get("DATA_TYPE"))).isEqualToIgnoringCase("CHARACTER VARYING");
        assertThat(((Number) column.get("CHARACTER_MAXIMUM_LENGTH")).intValue()).isEqualTo(50);
    }

    @Test
    @DisplayName("비추천 1~7·추천 8~14 태그 14개가 이름 그대로 저장되고 다시 읽힌다")
    void 태그_14개_저장_조회_왕복() {
        Review review = reviewRepository.save(Review.builder()
                .content("태그 왕복")
                .liked(true)
                .disliked(false)
                .build());
        List<ReviewTag> allTags = Arrays.asList(ReviewTag.values());
        for (ReviewTag tag : allTags) {
            reviewCategoryRepository.save(ReviewCategory.builder().review(review).tag(tag).build());
        }
        entityManager.flush();
        entityManager.clear();

        List<String> stored = jdbcTemplate.queryForList(
                "SELECT tag FROM review_category WHERE review_id = ? ORDER BY id", String.class, review.getId());
        assertThat(stored).containsExactlyElementsOf(allTags.stream().map(Enum::name).toList());

        List<ReviewTag> loaded = reviewCategoryRepository.findByReviewId(review.getId()).stream()
                .map(ReviewCategory::getTag)
                .toList();
        assertThat(loaded).containsExactlyInAnyOrderElementsOf(allTags);
    }
}
