package com.eatall.backend.domain.mapping;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

/**
 * 지도에서 강퇴된 사람 기록 (#201). 강퇴된 사람은 초대 링크로 다시 들어올 수 없다.
 * - 쓰는 때: 소유자가 멤버를 강퇴할 때(DELETE /api/map/{mapId}/members). 이미 있으면 그대로 둔다.
 * - 지우는 때: 소유자가 다시 받아들였을 때(초대 수락·참여 요청 수락으로 다시 멤버가 됨).
 * - 링크 참여만 이 기록을 본다. 소유자 직접 초대·참여 요청은 막지 않는다.
 * - 이 기능 배포 전의 강퇴는 기록이 없다(옛 초대 기록으로 추정하지 않음, PL 결정).
 * - 지도 삭제·회원 탈퇴 때는 외래 키 ON DELETE CASCADE로 DB가 지운다.
 */
@Entity
@Table(name = "map_member_ban",
        uniqueConstraints = @UniqueConstraint(name = "uk_map_member_ban_map_user", columnNames = {"map_id", "user_id"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class MapMemberBan extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "map_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Map map;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private User user;
}
