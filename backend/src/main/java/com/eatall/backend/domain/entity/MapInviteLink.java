package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * 지도 초대 링크 (#201). 소유자가 만들고, 링크를 가진 사람은 누구나 지도 정보를 보고 로그인 뒤 참여할 수 있다.
 * - token: 추측할 수 없는 무작위 값(43자). 지도 번호 등 아무 정보도 담지 않는다.
 * - 상태는 칸 두 개로 계산한다(enum 칸 없음, #133): 꺼짐 = disabledAt != null, 만료 = expiresAt <= 지금, 그 밖 = 쓸 수 있음.
 * - 끈 링크·만료 링크 행은 남겨 둔다(꺼짐·만료를 구분한 오류 코드를 주기 위해). 지도당 쓸 수 있는 링크는 하나(만들기에서 지도 행 잠금).
 * - 지도 삭제·소유자 탈퇴 때는 외래 키 ON DELETE CASCADE로 DB가 지운다(Map·User 엔티티와 삭제 코드는 그대로).
 */
@Entity
@Table(name = "map_invite_link",
        uniqueConstraints = @UniqueConstraint(name = "uk_map_invite_link_token", columnNames = "token"))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MapInviteLink extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "map_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Map map;

    // 링크를 만든 소유자. 소유자가 탈퇴하면 링크도 지워진다(주인 없는 지도의 링크가 살아 있지 않게)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User createdBy;

    @Column(name = "token", nullable = false, length = 64)
    private String token;

    // 만들 때 정해지고 늘어나지 않는다
    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    // 소유자가 끈 시각. null이면 켜져 있음
    @Column(name = "disabled_at")
    private LocalDateTime disabledAt;

    public boolean isDisabled() {
        return disabledAt != null;
    }

    public boolean isExpiredAt(LocalDateTime now) {
        return !expiresAt.isAfter(now);
    }

    public void disable(LocalDateTime now) {
        if (disabledAt == null) {
            disabledAt = now;
        }
    }
}
