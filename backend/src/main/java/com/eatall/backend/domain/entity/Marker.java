package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.FoodType;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import lombok.*;

import java.time.LocalDateTime;

@Entity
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

    @Column(nullable = false, length = 100)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, name = "food_category")
    private FoodType foodCategory;

    @Column(length = 120, name = "road_address")
    private String roadAddress;

    @NotNull
    @Column(nullable = false, name = "map_x")
    private Long mapX;

    @NotNull
    @Column(nullable = false, name = "map_y")
    private Long mapY;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @NotNull
    @Column(nullable = false, name = "is_deleted")
    private Boolean isDeleted;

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
