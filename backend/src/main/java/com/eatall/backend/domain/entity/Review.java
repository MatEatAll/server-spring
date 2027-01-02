package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.mapping.ReviewAnswer;
import com.eatall.backend.domain.mapping.ReviewCategory;
import com.eatall.backend.domain.mapping.ReviewPicture;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "review")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Review extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "marker_id")
    private Marker marker;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String content;

    @Column(name = "liked", nullable = false)
    private Boolean liked;

    @Column(name = "disliked", nullable = false)
    private Boolean disliked;

    // ReviewPicture 연동
    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ReviewPicture> pictures = new ArrayList<>();

    // ReviewCategory 연동
    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ReviewCategory> categories = new ArrayList<>();

    // ReviewAnswer 연동 (#229). review 표의 칸이 아니라 review_answer 쪽 목록이다
    @OneToMany(mappedBy = "review", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<ReviewAnswer> answers = new ArrayList<>();

    // 양방향 편의 메서드
    public void addPicture(ReviewPicture picture) {
        this.pictures.add(picture);
        picture.setReview(this);
    }

    public void clearPictures() {
        // orphanRemoval=true이므로 연관 해제 시 자식 자동 삭제
        for (ReviewPicture pic : this.pictures) {
            pic.setReview(null);
        }
        this.pictures.clear();
    }

    public void clearCategories() {
        for (ReviewCategory cat : this.categories) {
            cat.setReview(null);
        }
        this.categories.clear();
    }

    public void addAnswer(ReviewAnswer answer) {
        this.answers.add(answer);
        answer.setReview(this);
    }

    // orphanRemoval=true이므로 목록에서 빼면 행이 지워진다
    public void removeAnswer(ReviewAnswer answer) {
        this.answers.remove(answer);
    }

    // 내용/선호 업데이트 (변경감지 대상)
    public void update(String content, Boolean liked, Boolean disliked) {
        this.content = content;
        this.liked = liked;
        this.disliked = disliked;
    }
}
