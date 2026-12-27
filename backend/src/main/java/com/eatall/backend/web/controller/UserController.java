package com.eatall.backend.web.controller;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.code.status.SuccessStatus;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.service.FileService;
import com.eatall.backend.service.UserService;
import com.eatall.backend.web.dto.userdto.UserRequestDTO;
import com.eatall.backend.web.dto.userdto.UserResponseDTO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(name = "User", description = "유저 관련 API")
@Slf4j
@RestController
@RequestMapping("/api/user")
@RequiredArgsConstructor
public class UserController {
    private final UserService userService;
    private final FileService fileService;

    @Operation(summary = "인증처리", description = "이미 등록된 유저라면 로그인 처리, 등록되지 않은 유저라면 회원가입 처리를 합니다. 등록되지 않은 유저가 닉네임 없이 요청하면 USER404-1(가입되지 않은 회원)을 반환하며, 앱은 이 코드로 닉네임 입력 화면에 이동합니다.")
    @PostMapping("/authorize")
    public ApiResponse<?> processUser(
            @Valid @RequestBody UserRequestDTO.Authentication requestDto){

        return ApiResponse.onSuccess(userService.processUser(requestDto));
    }

    @Operation(summary = "닉네임 중복 체크", description = "닉네임 중복 여부를 검사합니다.")
    @GetMapping("/verification")
    public ApiResponse<?> verifyNickname(@RequestParam String nickname){
        userService.verifyNickname(nickname);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(summary = "유저명 검색", description = "지도 초대를 위해 유저 닉네임을 검색합니다.")
    @GetMapping("/search")
    public ApiResponse<?> searchUsers(@RequestParam String nickname){
        return ApiResponse.onSuccess(userService.searchUsers(nickname));
    }

    @Operation(summary = "내 정보 조회", description = "로그인한 사용자의 유저 아이디, 닉네임, 프로필 이미지(지도 목록과 같은 형태), 알림 수신 여부를 반환합니다. "
            + "토큰이 없으면 401 COMMON401, 만료된 토큰이면 401 TOKEN401-2, 잘못된 토큰이면 401 TOKEN401-3, 로그아웃한 토큰이면 401 TOKEN401-1, "
            + "탈퇴했거나 없는 사용자면 USER400-1(isSuccess=false)을 반환합니다.")
    @GetMapping("/me")
    public ApiResponse<UserResponseDTO.MyInfo> getMyInfo() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return ApiResponse.onSuccess(userService.getMyInfo(userId));
    }

    @Operation(summary = "프로필 이미지 조회", description = "업로드된 프로필 이미지 파일을 조회합니다.")
    @GetMapping("/profile-images/{filename}")
    public ResponseEntity<Resource> getProfileImage(@PathVariable String filename) {
        Resource resource = fileService.getProfileImageResource(filename);

        return ResponseEntity.ok()
                .contentType(fileService.getMediaType(filename))
                .header(HttpHeaders.CACHE_CONTROL, "max-age=31536000")
                .body(resource);
    }

    @Operation(summary = "프로필 사진 변경", description = "사용자의 업로드 프로필 이미지 또는 커스텀 이미지 타입을 변경합니다. "
            + "업로드 한도는 리뷰 사진과 같습니다: 사진 최대 10MB, 요청 전체 최대 110MB. 넘으면 HTTP 413 + FILE400-9(JSON).")
    @PatchMapping("/profile-image")
    public ApiResponse<?> updateProfileImage(
            @ModelAttribute UserRequestDTO.UpdateProfileImage requestDto,
            @RequestPart(value = "image", required = false) MultipartFile image){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        return ApiResponse.onSuccess(userService.updateProfileImage(userId, requestDto, image));
    }

    @Operation(summary = "FCM 토큰 업데이트", description = "사용자의 기기 FCM 토큰을 등록하거나 갱신합니다.")
    @PatchMapping("/fcm-token")
    public ApiResponse<?> updateFcmToken(
            @RequestBody UserRequestDTO.UpdateFcmToken requestDto){
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        userService.updateFcmToken(userId, requestDto.getFcmToken());
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(summary = "FCM 토큰 삭제", description = "사용자의 기기 FCM 토큰을 제거합니다.")
    @DeleteMapping("/fcm-token")
    public ApiResponse<?> clearFcmToken() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        userService.clearFcmToken(userId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }

    @Operation(summary = "알림 수신 설정 변경", description = "사용자의 푸시 알림 수신 여부 설정을 변경합니다.")
    @PatchMapping("/notification-setting")
    public ApiResponse<?> updateNotificationSetting(
            @RequestBody UserRequestDTO.UpdateNotificationSetting requestDto){
            Long userId = AuthenticationUtil.getAuthenticatedUserId();
            userService.updateNotificationSetting(userId, requestDto.getIsNotificationEnabled());
            return ApiResponse.onSuccess(SuccessStatus._OK);
        }

    @Operation(summary = "회원 탈퇴", description = "계정을 영구 삭제하고 탈퇴 처리를 합니다.")
    @DeleteMapping("/withdraw")
    public ApiResponse<?> withdraw() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        userService.withdraw(userId);
        return ApiResponse.onSuccess(SuccessStatus._OK);
    }
}
