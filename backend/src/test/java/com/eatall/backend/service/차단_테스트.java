package com.eatall.backend.service;

import com.eatall.backend.apiPayload.ApiResponse;
import com.eatall.backend.apiPayload.exception.GeneralException;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.InvitationStatus;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.UserBlock;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.UserBlockRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.controller.UserBlockController;
import com.eatall.backend.web.dto.blockdto.UserBlockResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #204 사용자 차단 서비스 단위 테스트: 자기 자신 거절, 멱등, 차단 때 상대가 보낸 대기 기록 닫기, 동시 차단 재시도.
 */
@DisplayName("사용자 차단 서비스 (#204)")
class 차단_테스트 {

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("UserBlockService")
    class 서비스 {

        @InjectMocks
        private UserBlockService userBlockService;

        @Mock
        private UserBlockRepository userBlockRepository;
        @Mock
        private UserRepository userRepository;
        @Mock
        private MapInvitationRepository mapInvitationRepository;

        private final User me = user(1L, "me");
        private final User target = user(2L, "target");

        @Test
        @DisplayName("자기 자신은 BLOCK400-1이고 저장소를 부르지 않는다")
        void 자기자신_BLOCK400_1() {
            assertThatThrownBy(() -> userBlockService.block(1L, 1L))
                    .isInstanceOf(GeneralException.class)
                    .satisfies(e -> assertThat(((GeneralException) e).getErrorReason().getCode()).isEqualTo("BLOCK400-1"));
            verifyNoInteractions(userBlockRepository, userRepository, mapInvitationRepository);
        }

        @Test
        @DisplayName("없는 사용자는 USER400-1이고 저장하지 않는다")
        void 없는_사용자_USER400_1() {
            given(userRepository.findById(1L)).willReturn(Optional.of(me));
            given(userRepository.findById(2L)).willReturn(Optional.empty());

            assertThatThrownBy(() -> userBlockService.block(1L, 2L))
                    .isInstanceOf(GeneralException.class)
                    .satisfies(e -> assertThat(((GeneralException) e).getErrorReason().getCode()).isEqualTo("USER400-1"));
            verify(userBlockRepository, never()).save(any());
        }

        @Test
        @DisplayName("새로 차단하면 저장하고, 상대가 나에게 보낸 대기 기록을 DECLINED로 닫는다")
        void 새_차단_저장_대기기록_닫기() {
            given(userRepository.findById(1L)).willReturn(Optional.of(me));
            given(userRepository.findById(2L)).willReturn(Optional.of(target));
            given(userBlockRepository.findByBlockerIdAndBlockedId(1L, 2L)).willReturn(Optional.empty());
            given(userBlockRepository.save(any(UserBlock.class))).willAnswer(invocation -> {
                UserBlock saved = invocation.getArgument(0);
                ReflectionTestUtils.setField(saved, "createdAt", LocalDateTime.of(2026, 12, 30, 15, 0, 0));
                return saved;
            });
            MapInvitation pending = MapInvitation.builder()
                    .map(Map.builder().id(9L).build()).sender(target).receiver(me).status(InvitationStatus.PENDING).build();
            given(mapInvitationRepository.findAllBySenderIdAndReceiverIdAndStatus(2L, 1L, InvitationStatus.PENDING))
                    .willReturn(List.of(pending));

            UserBlockResponseDTO.Block result = userBlockService.block(1L, 2L);

            assertThat(result.getBlockedUserId()).isEqualTo(2L);
            assertThat(result.getBlockedAt()).isEqualTo(LocalDateTime.of(2026, 12, 30, 15, 0, 0));
            assertThat(pending.getStatus()).isEqualTo(InvitationStatus.DECLINED);
            verify(userBlockRepository, times(1)).save(any(UserBlock.class));
        }

        @Test
        @DisplayName("이미 차단했으면 새로 저장하지 않고 처음 차단 시각을 준다")
        void 이미_차단_멱등() {
            given(userRepository.findById(1L)).willReturn(Optional.of(me));
            given(userRepository.findById(2L)).willReturn(Optional.of(target));
            UserBlock existing = UserBlock.builder().blocker(me).blocked(target).build();
            ReflectionTestUtils.setField(existing, "createdAt", LocalDateTime.of(2026, 12, 1, 9, 0, 0));
            given(userBlockRepository.findByBlockerIdAndBlockedId(1L, 2L)).willReturn(Optional.of(existing));

            UserBlockResponseDTO.Block result = userBlockService.block(1L, 2L);

            assertThat(result.getBlockedAt()).isEqualTo(LocalDateTime.of(2026, 12, 1, 9, 0, 0));
            verify(userBlockRepository, never()).save(any());
        }

        @Test
        @DisplayName("풀기는 차단 행이 없어도 성공한다")
        void 풀기_멱등() {
            given(userRepository.findById(1L)).willReturn(Optional.of(me));
            given(userBlockRepository.deleteByBlockerIdAndBlockedId(1L, 2L)).willReturn(0);

            userBlockService.unblock(1L, 2L);

            verify(userBlockRepository).deleteByBlockerIdAndBlockedId(1L, 2L);
        }
    }

    @Nested
    @ExtendWith(MockitoExtension.class)
    @DisplayName("UserBlockController 동시 차단")
    class 컨트롤러 {

        @InjectMocks
        private UserBlockController controller;

        @Mock
        private UserBlockService userBlockService;

        @BeforeEach
        void setAuthenticatedUserId() {
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(new UsernamePasswordAuthenticationToken(1L, null, Collections.emptyList()));
            SecurityContextHolder.setContext(context);
        }

        @AfterEach
        void clearContext() {
            SecurityContextHolder.clearContext();
        }

        @Test
        @DisplayName("같은 차단을 거의 동시에 두 번 보내 유일 제약에 걸리면 한 번 더 처리해 성공으로 답한다")
        void 동시_차단_유일제약_충돌은_다시_처리해_성공() {
            UserBlockResponseDTO.Block saved = UserBlockResponseDTO.Block.builder()
                    .blockedUserId(2L).blockedAt(LocalDateTime.of(2026, 12, 30, 15, 0, 0)).build();
            given(userBlockService.block(1L, 2L))
                    .willThrow(new DataIntegrityViolationException("uk_user_block_blocker_blocked"))
                    .willReturn(saved);

            ApiResponse<UserBlockResponseDTO.Block> response = controller.block(2L);

            assertThat(response.getIsSuccess()).isTrue();
            assertThat(response.getResult().getBlockedUserId()).isEqualTo(2L);
            verify(userBlockService, times(2)).block(1L, 2L);
        }

        @Test
        @DisplayName("다시 처리해도 충돌하면 예외를 그대로 낸다(재시도는 1번만)")
        void 두번째도_충돌하면_예외() {
            given(userBlockService.block(1L, 2L))
                    .willThrow(new DataIntegrityViolationException("first"))
                    .willThrow(new DataIntegrityViolationException("second"));

            assertThatThrownBy(() -> controller.block(2L)).isInstanceOf(DataIntegrityViolationException.class);
            verify(userBlockService, times(2)).block(1L, 2L);
        }
    }

    private static User user(Long id, String nickname) {
        return User.builder().id(id).nickname(nickname).roleName(RoleType.ROLE_USER).build();
    }
}
