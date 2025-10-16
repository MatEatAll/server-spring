package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.FoodType;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "marker")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Marker extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "map_id")
    private Map map;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(name = "marker_name", nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column( name = "food_category", nullable = false)
    private FoodType foodCategory;

    @Column(name = "road_address", length = 120)
    private String roadAddress;

    @NotNull
    @Column(name = "map_x", nullable = false)
    private Long mapX;

    @NotNull
    @Column(name = "map_y", nullable = false)
    private Long mapY;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @NotNull
    @Column(name = "is_deleted", nullable = false)
    private Boolean isDeleted;

    @Builder.Default
    @OneToMany(mappedBy = "marker", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Review> reviews = new ArrayList<>();

    // 지도 추가
    public void setMap(Map map) {
        this.map = map;
    }

    // 소프트 삭제 메서드
    public void softDelete() {
        this.isDeleted = true;
        this.deletedAt = LocalDateTime.now();
    }

    // 복구 메서드
    public void restore(){
        this.isDeleted = false;
        this.deletedAt = null;
    }

    // 완전 삭제 가능 여부 확인 (30일 경과)
    public boolean canPermanentlyDelete() {
        return this.deletedAt != null && this.deletedAt.isBefore(LocalDateTime.now().minusDays(30));
    }

    // 활성 상태 확인
    public boolean isActive() {
        return !this.isDeleted;
    }
}
