package com.eatall.backend.web.controller.chat;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.service.chat.ChatService;
import com.eatall.backend.web.dto.chatdto.ChatMessageResponse;
import com.eatall.backend.web.dto.chatdto.ChatRoomResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
public class ChatController {
    private final ChatService chatService;

    @PostMapping("/rooms")
    public ApiResponse<ChatRoomResponse> createRoom() {
        return ApiResponse.onSuccess(chatService.createRoom());
    }

    @GetMapping("/rooms")
    public ApiResponse<?> getRooms(
            @PageableDefault(size = 20) Pageable pageable) {

        return ApiResponse.onSuccess(chatService.findRoomsForCurrentUser(pageable));
    }

    @GetMapping("/rooms/{roomId}/messages")
    public ApiResponse<List<ChatMessageResponse>> findRecentMessages(
            @PathVariable Long roomId,
            @RequestParam(defaultValue = "50") int size
    ) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return ApiResponse.onSuccess(chatService.findRecentMessages(roomId, size, userId));
    }

    @PostMapping("/rooms/{roomId}/close")
    public ApiResponse<ChatMessageResponse> closeRoom(@PathVariable Long roomId) {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return ApiResponse.onSuccess(chatService.closeRoom(roomId, userId));
    }
}
