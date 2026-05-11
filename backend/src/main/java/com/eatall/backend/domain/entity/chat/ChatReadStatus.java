package com.eatall.backend.domain.entity.chat;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.entity.User;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "chat_read_statuses", uniqueConstraints = {
        @UniqueConstraint(name = "uk_chat_read_status_room_user", columnNames = {"room_id", "user_id"})
})
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class ChatReadStatus extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "room_id", nullable = false)
    private ChatRoom room;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    @Column(name = "last_read_message_id")
    private Long lastReadMessageId;

    public void updateLastReadMessageId(Long lastReadMessageId) {
        if (lastReadMessageId == null) {
            return;
        }
        if (this.lastReadMessageId == null || this.lastReadMessageId < lastReadMessageId) {
            this.lastReadMessageId = lastReadMessageId;
        }
    }
}
