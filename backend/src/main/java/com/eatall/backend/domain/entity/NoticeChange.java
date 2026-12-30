package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.NoticeChangeKind;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 업데이트 공지의 변화 한 줄 (#214). 공지 1 : 변화 N, sort_order = 관리자가 보낸 배열 위치(0부터).
 * (notice_id, sort_order)에 유일 제약을 두지 않는다: 목록을 통째로 바꿀 때 Hibernate가 INSERT를 DELETE보다 먼저 해서 걸린다.
 * 공지를 소프트 삭제해도 행·그림 파일은 그대로 둔다.
 */
@Entity
@Table(name = "notice_changes")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class NoticeChange extends BaseEntity {

    public static final int TEXT_MAX_LENGTH = 40;
    public static final int NOTE_MAX_LENGTH = 40;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "notice_id", nullable = false)
    private Notice notice;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "kind", nullable = false, length = 10)
    private NoticeChangeKind kind;

    @Column(name = "text", nullable = false, length = TEXT_MAX_LENGTH)
    private String text;

    @Column(name = "note", length = NOTE_MAX_LENGTH)
    private String note;

    // 밝은 화면 그림 주소 (없으면 null)
    @Column(name = "image_url")
    private String imageUrl;

    // 어두운 화면 그림 주소 (없으면 null)
    @Column(name = "image_dark_url")
    private String imageDarkUrl;

    void assignNotice(Notice notice) {
        this.notice = notice;
    }
}
