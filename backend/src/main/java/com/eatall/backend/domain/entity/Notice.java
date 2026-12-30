package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.NoticeType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 공지사항 (#199). 관리자만 쓰고, 지우면 deleted_at만 채운다(소프트 삭제).
 * 조회 쿼리는 모두 deleted_at IS NULL인 행만 읽는다.
 * #214: 종류(type)·앱 버전(app_version) 칸과 변화 목록(notice_changes)을 더했다. 새 칸은 모두 null 허용이라
 * 기존 행은 그대로이고, type이 null인 기존 공지는 NOTICE로 읽는다(getTypeOrDefault).
 * content는 NOT NULL 그대로 둔다(ddl-auto: update가 null 허용 여부를 바꾸지 않음). UPDATE 공지는 빈 문자열을 저장한다.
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
    public static final int APP_VERSION_MAX_LENGTH = 20;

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

    // MySQL enum 칸이 되지 않도록 글자 칸으로 매핑한다(#133). null = #214 전 공지 → NOTICE
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "type", length = 10)
    private NoticeType type;

    @Column(name = "app_version", length = APP_VERSION_MAX_LENGTH)
    private String appVersion;

    // 관리자가 보낸 순서(sort_order)대로. 수정은 목록을 통째로 바꾼다(replaceChanges)
    @Builder.Default
    @OneToMany(mappedBy = "notice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC")
    private List<NoticeChange> changes = new ArrayList<>();

    public NoticeType getTypeOrDefault() {
        return type != null ? type : NoticeType.NOTICE;
    }

    public void update(NoticeType type, String title, String content, String appVersion) {
        this.type = type;
        this.title = title;
        this.content = content;
        this.appVersion = appVersion;
    }

    /** 변화 목록을 통째로 바꾼다. 컬렉션 객체는 바꾸지 않는다(orphanRemoval). */
    public void replaceChanges(List<NoticeChange> newChanges) {
        this.changes.clear();
        for (NoticeChange change : newChanges) {
            change.assignNotice(this);
            this.changes.add(change);
        }
    }

    public void softDelete() {
        this.deletedAt = LocalDateTime.now();
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }
}
