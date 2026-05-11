package com.eatall.backend.web.dto.chatdto;

import com.eatall.backend.domain.entity.chat.ChatMessageType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatMessageRequest {
    @NotNull
    private Long roomId;

    @NotNull
    @Builder.Default
    private ChatMessageType type = ChatMessageType.MESSAGE;

    @Size(max = 2000)
    private String content;

    private Long lastReadMessageId;
}
