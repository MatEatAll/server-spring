package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Review;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.ReviewPicture;
import com.eatall.backend.repository.ReviewRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * #204 신고 처리(내리기)에서 사진 파일은 DB 커밋 뒤에만 지운다(롤백되면 남긴다) — #135·#197과 같은 방식.
 * 관리자 API 테스트는 테스트 트랜잭션이 롤백되어 커밋 뒤 처리를 볼 수 없으므로 여기서 트랜잭션 동기화를 직접 돌린다.
 */
@DisplayName("신고 내리기 - 파일은 커밋 뒤 삭제 (#204)")
class 신고_내리기_파일_테스트 {

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static void 커밋() {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        assertThat(synchronizations).as("커밋 뒤 처리가 등록되어야 한다").isNotEmpty();
        synchronizations.forEach(s -> {
            s.afterCommit();
            s.afterCompletion(TransactionSynchronization.STATUS_COMMITTED);
        });
    }

    private static void 롤백() {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(s -> s.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
    }

    private static Review reviewWithPictures(String... urls) {
        Review review = Review.builder().id(10L).content("리뷰").liked(true).disliked(false).build();
        for (String url : urls) {
            review.addPicture(ReviewPicture.builder().picture(url).build());
        }
        return review;
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("리뷰")
    class 리뷰 {

        @InjectMocks
        private ReviewService reviewService;
        @Mock
        private ReviewRepository reviewRepository;
        @Mock
        private FileService fileService;

        @Test
        @DisplayName("리뷰 삭제(REMOVE): 행은 지우고, 사진 파일은 커밋 전에는 그대로 두었다가 커밋 뒤 지운다")
        void 리뷰_삭제_파일은_커밋_뒤() {
            Review review = reviewWithPictures("/api/reviews/images/a.jpg", "/api/reviews/images/b.jpg");

            TransactionSynchronizationManager.initSynchronization();
            reviewService.deleteReviewWithFiles(review);

            verify(reviewRepository).delete(review);
            verify(fileService, never()).deleteFile(anyString());
            커밋();
            verify(fileService).deleteFile("a.jpg");
            verify(fileService).deleteFile("b.jpg");
        }

        @Test
        @DisplayName("롤백되면 사진 파일을 지우지 않는다")
        void 롤백되면_파일_남김() {
            Review review = reviewWithPictures("/api/reviews/images/a.jpg");

            TransactionSynchronizationManager.initSynchronization();
            reviewService.deleteReviewWithFiles(review);
            롤백();

            verify(fileService, never()).deleteFile(any());
        }

        @Test
        @DisplayName("사진 일부 내리기(REMOVE_PICTURES): 파일명으로 맞춰 지정한 사진만 빼고, 그 파일만 커밋 뒤 지운다")
        void 사진_일부_내리기() {
            Review review = reviewWithPictures("/api/reviews/images/a.jpg", "/api/reviews/images/b.jpg");

            TransactionSynchronizationManager.initSynchronization();
            int removed = reviewService.removePicturesByModerator(review, List.of("https://other-host/x/b.jpg", "nope.jpg"));

            assertThat(removed).isEqualTo(1);
            assertThat(review.getPictures()).extracting(ReviewPicture::getPicture).containsExactly("/api/reviews/images/a.jpg");
            verify(fileService, never()).deleteFile(anyString());
            커밋();
            verify(fileService).deleteFile("b.jpg");
            verify(fileService, never()).deleteFile("a.jpg");
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("지도")
    class 지도 {

        @InjectMocks
        private MapService mapService;
        @Mock
        private FileService fileService;

        @Test
        @DisplayName("지도 가리기(REMOVE): 제목·설명을 바꾸고 대표 사진을 비운 뒤 사진 파일은 커밋 뒤 지운다")
        void 지도_가리기_파일은_커밋_뒤() {
            Map map = Map.builder().id(5L).title("나쁜 지도").description("나쁜 설명")
                    .thumbnailUrl("/api/reviews/images/map_x.jpg").build();

            TransactionSynchronizationManager.initSynchronization();
            mapService.hideMapByModerator(map);

            assertThat(map.getTitle()).isEqualTo(MapService.MODERATED_MAP_TITLE);
            assertThat(map.getDescription()).isEmpty();
            assertThat(map.getThumbnailUrl()).isNull();
            verify(fileService, never()).deleteFile(any());
            커밋();
            verify(fileService).deleteFile("/api/reviews/images/map_x.jpg");
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("사용자")
    class 사용자 {

        @InjectMocks
        private UserService userService;
        @Mock
        private FileService fileService;

        @Test
        @DisplayName("프로필 사진 내리기(REMOVE_PICTURES): 기본 그림 CAT으로 바꾸고 올린 사진 파일은 커밋 뒤 지운다")
        void 프로필_기본그림_파일은_커밋_뒤() {
            User user = User.builder().id(3L).nickname("bad").roleName(RoleType.ROLE_USER)
                    .profileImage("/api/users/profile-images/p.jpg").build();

            TransactionSynchronizationManager.initSynchronization();
            boolean changed = userService.resetProfileImageByModerator(user);

            assertThat(changed).isTrue();
            assertThat(user.getProfileImage()).isNull();
            assertThat(user.getCustomImageType()).isEqualTo(ImageType.CAT);
            verify(fileService, never()).deleteProfileImage(any());
            커밋();
            verify(fileService).deleteProfileImage("/api/users/profile-images/p.jpg");
        }

        @Test
        @DisplayName("올린 사진이 없으면 파일은 건드리지 않고 그림만 CAT으로 둔다")
        void 올린_사진_없으면_파일_안건드림() {
            User user = User.builder().id(3L).nickname("bad").roleName(RoleType.ROLE_USER)
                    .customImageType(ImageType.LION).build();

            TransactionSynchronizationManager.initSynchronization();
            boolean changed = userService.resetProfileImageByModerator(user);

            assertThat(changed).isFalse();
            assertThat(user.getCustomImageType()).isEqualTo(ImageType.CAT);
            verify(fileService, never()).deleteProfileImage(any());
        }
    }
}
