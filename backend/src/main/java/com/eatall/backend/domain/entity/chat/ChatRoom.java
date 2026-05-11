package com.eatall.backend.domain.entity.chat;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "chat_rooms")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ChatRoom extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private User customer;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "closed", nullable = false)
    @Builder.Default
    private boolean closed = false;

    public boolean canAccess(User user) {
        return isAdmin(user) || customer.getId().equals(user.getId());
    }

    public SenderType resolveSenderType(User user) {
        if (isAdmin(user)) {
            return SenderType.ADMIN;
        }
        if (customer.getId().equals(user.getId())) {
            return SenderType.USER;
        }
        throw new IllegalArgumentException("채팅방 참여자가 아닙니다.");
    }

    public void close() {
        this.closed = true;
    }

    private boolean isAdmin(User user) {
        return RoleType.ROLE_ADMIN.equals(user.getRoleName());
    }
}
