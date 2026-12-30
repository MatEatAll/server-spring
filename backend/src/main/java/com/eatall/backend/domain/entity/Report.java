package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.ReportAction;
import com.eatall.backend.domain.enums.ReportReason;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 신고 (#204, 설계 §2·§5). 로그인 사용자가 리뷰·마커·지도·사용자를 신고하고 관리자가 처리한다.
 * - 같은 (신고자, 종류, 대상)은 한 행뿐이다. 처리 대기 중에 다시 신고하면 그 행을 그대로 돌려주고(D1),
 *   처리된 뒤 다시 신고하면 그 행을 PENDING으로 되살린다.
 * - 대상 번호(target_id)·대상 사용자(target_user_id)·처리자(processed_by)에는 외래 키를 걸지 않는다(대상이 지워져도 기록은 남아야 함).
 * - 신고자가 탈퇴하면 reporter_id를 비운다(UserWithdrawalCleaner + 외래 키 ON DELETE SET NULL 이중 대비). MySQL 유일 제약은 null을 여럿 허용한다.
 * - 종류·이유·상태·조치는 enum 이름을 글자 칸에 저장한다(#133: MySQL enum 칸이면 값을 더할 때 DB가 거절). 늘 대문자 이름만 저장하므로
 *   MySQL 기본 정렬 규칙(대소문자 무시)에서도 유일 제약 판단이 달라지지 않는다.
 */
@Entity
@Table(name = "report",
        uniqueConstraints = @UniqueConstraint(name = "uk_report_reporter_target",
                columnNames = {"reporter_id", "target_type", "target_id"}),
        indexes = {
                @Index(name = "idx_report_status_reported_at", columnList = "status, reported_at"),
                @Index(name = "idx_report_target", columnList = "target_type, target_id")
        })
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class Report extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reporter_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private User reporter;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "target_type", length = 20, nullable = false)
    private ReportTargetType targetType;

    @Column(name = "target_id", nullable = false)
    private Long targetId;

    // 대상의 작성자·만든 사람·소유자·사용자 본인(신고 시점). 없으면(탈퇴 등) null
    @Column(name = "target_user_id")
    private Long targetUserId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "reason", length = 30, nullable = false)
    private ReportReason reason;

    @Column(name = "detail", length = 500)
    private String detail;

    // 신고 당시 대상 내용(JSON). 글이 수정·삭제돼도 운영자가 신고 당시 내용을 볼 수 있게
    @Column(name = "target_snapshot", columnDefinition = "TEXT")
    private String targetSnapshot;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", length = 20, nullable = false)
    private ReportStatus status;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "action", length = 30)
    private ReportAction action;

    @Column(name = "admin_memo", length = 500)
    private String adminMemo;

    @Column(name = "processed_by")
    private Long processedBy;

    @Column(name = "processed_at")
    private LocalDateTime processedAt;

    // 신고 시각. 처음 신고 때 정하고, 처리된 신고를 다시 해 되살릴 때 새 시각으로 바꾼다(created_at은 처음 행 시각 그대로)
    @Column(name = "reported_at", nullable = false)
    private LocalDateTime reportedAt;

    public boolean isPending() {
        return status == ReportStatus.PENDING;
    }

    /** 처리된 신고를 다시 신고했을 때: 처리 기록을 지우고 새 이유·덧붙임·스냅숏으로 처리 대기로 되돌린다. */
    public void revive(ReportReason reason, String detail, Long targetUserId, String targetSnapshot, LocalDateTime now) {
        this.reason = reason;
        this.detail = detail;
        this.targetUserId = targetUserId;
        this.targetSnapshot = targetSnapshot;
        this.status = ReportStatus.PENDING;
        this.action = null;
        this.adminMemo = null;
        this.processedBy = null;
        this.processedAt = null;
        this.reportedAt = now;
    }

    /** 관리자 처리: RESOLVED(조치) 또는 DISMISSED(기각)로 닫는다. */
    public void close(ReportStatus status, ReportAction action, Long adminId, String memo, LocalDateTime now) {
        this.status = status;
        this.action = action;
        this.processedBy = adminId;
        this.adminMemo = memo;
        this.processedAt = now;
    }
}
