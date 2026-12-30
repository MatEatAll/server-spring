package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * 사용자 차단 기록 (#204). blocker가 blocked를 차단했다. 한 방향이다(blocked는 차단 사실을 모른다).
 * - 차단한 사람에게: blocked의 리뷰 숨김, 멤버 목록·마커·내 지도 목록에서 이름 가림, blocked의 마커·리뷰 알림 안 감.
 * - blocked는 blocker를 지도에 초대하거나 blocker의 지도에 참여 요청·초대 링크 참여를 할 수 없다.
 * - 차단 시각은 created_at(BaseEntity). 같은 (blocker, blocked)는 한 행뿐이다.
 * - 회원 탈퇴 때는 UserWithdrawalCleaner가 지우고, 외래 키 ON DELETE CASCADE로도 지워진다(이중 대비).
 */
@Entity
@Table(name = "user_block",
        uniqueConstraints = @UniqueConstraint(name = "uk_user_block_blocker_blocked", columnNames = {"blocker_id", "blocked_id"}),
        indexes = @Index(name = "idx_user_block_blocked", columnList = "blocked_id"))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class UserBlock extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocker_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User blocker;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "blocked_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User blocked;
}
