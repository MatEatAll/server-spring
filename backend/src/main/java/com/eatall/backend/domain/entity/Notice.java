package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * 공지사항 (#199). 관리자만 쓰고, 지우면 deleted_at만 채운다(소프트 삭제).
 * 조회 쿼리는 모두 deleted_at IS NULL인 행만 읽는다.
 */
@Entity
@Table(name = "notices", indexes = {
        @Index(name = "idx_notices_deleted_created", columnList = "deleted_at, created_at, id")
})
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Notice extends BaseEntity {

    public static final int TITLE_MAX_LENGTH = 100;
    public static final int CONTENT_MAX_LENGTH = 5000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "title", nullable = false, length = TITLE_MAX_LENGTH)
    private String title;

    // 줄바꿈(\n, \r\n)을 포함해 받은 그대로 저장한다
    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    public void update(String title, String content) {
        this.title = title;
        this.content = content;
    }

    public void softDelete() {
        this.deletedAt = LocalDateTime.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
