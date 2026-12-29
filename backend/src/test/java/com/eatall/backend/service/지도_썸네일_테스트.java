package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.GeneralException;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapInvitationRepository;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #197 지도 대표 사진 올리기·바꾸기·지우기와 지도 삭제 때 사진 파일 정리.
 * 소유자(OWNER)만 바꿀 수 있고, 옛 파일은 DB 커밋 뒤에 지운다(롤백되면 새 파일을 지운다).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("지도 대표 사진 (#197)")
class 지도_썸네일_테스트 {

    private static final Long USER_ID = 1L;
    private static final Long MAP_ID = 100L;
    private static final String OLD_URL = "/api/reviews/images/map_old-1111.jpg";
    private static final String NEW_URL = "/api/reviews/images/map_new-2222.jpg";

    @InjectMocks
    private MapService mapService;

    @Mock
    private UserRepository userRepository;
    @Mock
    private MapRepository mapRepository;
    @Mock
    private MapParticipationRepository mapParticipationRepository;
    @Mock
    private MapInvitationRepository mapInvitationRepository;
    @Mock
    private FileService fileService;

    private User user;

    @BeforeEach
    void setUp() {
        user = User.builder().id(USER_ID).nickname("owner").email("o@test.com").roleName(RoleType.ROLE_USER).build();
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(USER_ID.toString(), null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private Map mapWithThumbnail(String thumbnailUrl) {
        return Map.builder().id(MAP_ID).title("지도").description("설명")
                .default_authority(MapAuthority.READ).thumbnailUrl(thumbnailUrl).build();
    }

    private void 참여(Map map, MapRole role, MapAuthority authority) {
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(map));
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, USER_ID)).willReturn(Optional.of(
                MapParticipation.builder().map(map).user(user).role(role).authority(authority).build()));
    }

    private static MockMultipartFile jpg() {
        return new MockMultipartFile("image", "photo.jpg", "image/jpeg", new byte[]{1, 2, 3});
    }

    private static void 코드_확인(ErrorStatus expected, GeneralException e) {
        Assertions.assertEquals(expected.getReason().getCode(), e.getErrorReason().getCode());
    }

    // ---- 올리기·바꾸기 ----

    @Test
    @DisplayName("소유자가 올리면 저장한 주소를 지도에 넣고 {mapId, thumbnailUrl}로 돌려준다")
    void 소유자가_올리면_저장한_주소를_지도에_넣고_돌려준다() {
        Map map = mapWithThumbnail(null);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.saveMapThumbnail(any())).willReturn(NEW_URL);

        MapResponseDTO.Thumbnail response = mapService.updateThumbnail(MAP_ID, jpg());

        Assertions.assertEquals(MAP_ID, response.getMapId());
        Assertions.assertEquals(NEW_URL, response.getThumbnailUrl());
        Assertions.assertEquals(NEW_URL, map.getThumbnailUrl());
        // 옛 사진이 없으면 지울 것도 없다
        verify(fileService, never()).deleteFile(any());
    }

    @Test
    @DisplayName("바꾸면 커밋된 뒤에만 옛 파일을 지우고, 새 파일은 남긴다")
    void 바꾸면_커밋_뒤에_옛_파일을_지운다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.saveMapThumbnail(any())).willReturn(NEW_URL);
        given(fileService.deleteFile(OLD_URL)).willReturn(true);

        TransactionSynchronizationManager.initSynchronization();
        MapResponseDTO.Thumbnail response = mapService.updateThumbnail(MAP_ID, jpg());

        Assertions.assertEquals(NEW_URL, response.getThumbnailUrl());
        verify(fileService, never()).deleteFile(any()); // 커밋 전에는 지우지 않는다

        완료_알림(TransactionSynchronization.STATUS_COMMITTED);

        verify(fileService).deleteFile(OLD_URL);
        verify(fileService, never()).deleteFile(NEW_URL);
    }

    @Test
    @DisplayName("롤백되면 이번에 저장한 새 파일을 지우고 옛 파일은 남긴다")
    void 롤백되면_새_파일을_지우고_옛_파일은_남긴다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.saveMapThumbnail(any())).willReturn(NEW_URL);
        given(fileService.deleteFile(NEW_URL)).willReturn(true);

        TransactionSynchronizationManager.initSynchronization();
        mapService.updateThumbnail(MAP_ID, jpg());
        완료_알림(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(fileService).deleteFile(NEW_URL);
        verify(fileService, never()).deleteFile(OLD_URL);
    }

    @Test
    @DisplayName("소유자가 아닌 멤버(ALL 권한이어도)의 올리기는 MAP400-3이고 파일을 저장하지 않는다")
    void 소유자가_아닌_멤버의_올리기는_MAP400_3이고_파일을_저장하지_않는다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.MEMBER, MapAuthority.ALL);

        GeneralException e = Assertions.assertThrows(GeneralException.class,
                () -> mapService.updateThumbnail(MAP_ID, jpg()));

        코드_확인(ErrorStatus.MAP_NOT_OWNER, e);
        verifyNoInteractions(fileService);
        Assertions.assertEquals(OLD_URL, map.getThumbnailUrl());
    }

    @Test
    @DisplayName("참여하지 않은 사용자의 올리기는 MAP_PARTICIPANT400-1")
    void 참여하지_않은_사용자는_MAP_PARTICIPANT400_1() {
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.of(mapWithThumbnail(null)));
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, USER_ID)).willReturn(Optional.empty());

        GeneralException e = Assertions.assertThrows(GeneralException.class,
                () -> mapService.updateThumbnail(MAP_ID, jpg()));

        코드_확인(ErrorStatus.MAP_PARTICIPANT_NOT_EXISTS, e);
        verifyNoInteractions(fileService);
    }

    @Test
    @DisplayName("없는 지도의 올리기·지우기는 MAP400-1")
    void 없는_지도는_MAP400_1() {
        given(mapRepository.findById(MAP_ID)).willReturn(Optional.empty());

        GeneralException upload = Assertions.assertThrows(GeneralException.class,
                () -> mapService.updateThumbnail(MAP_ID, jpg()));
        GeneralException delete = Assertions.assertThrows(GeneralException.class,
                () -> mapService.deleteThumbnail(MAP_ID));

        코드_확인(ErrorStatus.MAP_NOT_EXISTS, upload);
        코드_확인(ErrorStatus.MAP_NOT_EXISTS, delete);
        verifyNoInteractions(fileService);
    }

    @Test
    @DisplayName("이미지 파트가 없거나 빈 파일이면 FILE400-3이고 지도 값은 그대로다")
    void 이미지_파트가_없으면_FILE400_3() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);

        GeneralException none = Assertions.assertThrows(GeneralException.class,
                () -> mapService.updateThumbnail(MAP_ID, null));
        GeneralException empty = Assertions.assertThrows(GeneralException.class,
                () -> mapService.updateThumbnail(MAP_ID, new MockMultipartFile("image", "a.jpg", "image/jpeg", new byte[0])));

        코드_확인(ErrorStatus.EMPTY_FILE, none);
        코드_확인(ErrorStatus.EMPTY_FILE, empty);
        verifyNoInteractions(fileService);
        Assertions.assertEquals(OLD_URL, map.getThumbnailUrl());
    }

    @Test
    @DisplayName("옛 파일 삭제가 실패해도 바꾸기는 성공한다 (WARN 로그만)")
    void 파일_삭제가_실패해도_요청은_성공한다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.saveMapThumbnail(any())).willReturn(NEW_URL);
        given(fileService.deleteFile(OLD_URL)).willReturn(false);

        MapResponseDTO.Thumbnail response = mapService.updateThumbnail(MAP_ID, jpg());

        Assertions.assertEquals(NEW_URL, response.getThumbnailUrl());
        verify(fileService).deleteFile(OLD_URL);
    }

    @Test
    @DisplayName("옛 파일 삭제 중 예외가 나도 커밋 뒤 처리에서 삼키고 다음으로 넘어간다")
    void 파일_삭제_예외도_삼킨다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.saveMapThumbnail(any())).willReturn(NEW_URL);
        given(fileService.deleteFile(OLD_URL)).willThrow(new RuntimeException("disk"));

        TransactionSynchronizationManager.initSynchronization();
        mapService.updateThumbnail(MAP_ID, jpg());

        Assertions.assertDoesNotThrow(() -> 완료_알림(TransactionSynchronization.STATUS_COMMITTED));
    }

    // ---- 지우기 ----

    @Test
    @DisplayName("지우면 thumbnailUrl이 null이 되고 커밋 뒤 파일을 지운다")
    void 지우면_null이고_커밋_뒤_파일을_지운다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);
        given(fileService.deleteFile(OLD_URL)).willReturn(true);

        TransactionSynchronizationManager.initSynchronization();
        MapResponseDTO.Thumbnail response = mapService.deleteThumbnail(MAP_ID);

        Assertions.assertEquals(MAP_ID, response.getMapId());
        Assertions.assertNull(response.getThumbnailUrl());
        Assertions.assertNull(map.getThumbnailUrl());
        verify(fileService, never()).deleteFile(any());

        완료_알림(TransactionSynchronization.STATUS_COMMITTED);
        verify(fileService).deleteFile(OLD_URL);
    }

    @Test
    @DisplayName("지우기가 롤백되면 파일을 지우지 않는다")
    void 지우기가_롤백되면_파일을_남긴다() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.OWNER, MapAuthority.ALL);

        TransactionSynchronizationManager.initSynchronization();
        mapService.deleteThumbnail(MAP_ID);
        완료_알림(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(fileService, never()).deleteFile(any());
    }

    @Test
    @DisplayName("사진이 없는 지도의 지우기도 성공하고 파일은 건드리지 않는다")
    void 사진이_없는_지도의_지우기는_성공한다() {
        참여(mapWithThumbnail(null), MapRole.OWNER, MapAuthority.ALL);

        MapResponseDTO.Thumbnail response = mapService.deleteThumbnail(MAP_ID);

        Assertions.assertNull(response.getThumbnailUrl());
        verifyNoInteractions(fileService);
    }

    @Test
    @DisplayName("소유자가 아닌 멤버의 지우기는 MAP400-3이고 사진은 그대로다")
    void 소유자가_아닌_멤버의_지우기는_MAP400_3() {
        Map map = mapWithThumbnail(OLD_URL);
        참여(map, MapRole.MEMBER, MapAuthority.ALL);

        GeneralException e = Assertions.assertThrows(GeneralException.class,
                () -> mapService.deleteThumbnail(MAP_ID));

        코드_확인(ErrorStatus.MAP_NOT_OWNER, e);
        Assertions.assertEquals(OLD_URL, map.getThumbnailUrl());
        verifyNoInteractions(fileService);
    }

    @Test
    @DisplayName("지도 사진 파일(map_ 접두어)이 아닌 주소는 지우지 않는다 (리뷰 사진 보호)")
    void 지도_사진이_아닌_주소는_지우지_않는다() {
        Map map = mapWithThumbnail("/api/reviews/images/review-photo.jpg");
        참여(map, MapRole.OWNER, MapAuthority.ALL);

        mapService.deleteThumbnail(MAP_ID);

        Assertions.assertNull(map.getThumbnailUrl());
        verify(fileService, never()).deleteFile(any());
    }

    // ---- 지도 삭제 ----

    @Test
    @DisplayName("지도를 지우면 커밋 뒤 대표 사진 파일도 지운다")
    void 지도를_지우면_커밋_뒤_썸네일_파일을_지운다() {
        Map map = mapWithThumbnail(OLD_URL);
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, USER_ID)).willReturn(Optional.of(
                MapParticipation.builder().map(map).user(user).role(MapRole.OWNER).authority(MapAuthority.ALL).build()));
        given(fileService.deleteFile(OLD_URL)).willReturn(true);

        TransactionSynchronizationManager.initSynchronization();
        mapService.deleteMap(MAP_ID);

        verify(mapRepository).delete(map);
        verify(fileService, never()).deleteFile(any());
        완료_알림(TransactionSynchronization.STATUS_COMMITTED);
        verify(fileService).deleteFile(OLD_URL);
    }

    @Test
    @DisplayName("지도 삭제가 롤백되면 사진 파일을 지우지 않는다")
    void 지도_삭제가_롤백되면_파일을_남긴다() {
        Map map = mapWithThumbnail(OLD_URL);
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, USER_ID)).willReturn(Optional.of(
                MapParticipation.builder().map(map).user(user).role(MapRole.OWNER).authority(MapAuthority.ALL).build()));

        TransactionSynchronizationManager.initSynchronization();
        mapService.deleteMap(MAP_ID);
        완료_알림(TransactionSynchronization.STATUS_ROLLED_BACK);

        verify(fileService, never()).deleteFile(any());
    }

    @Test
    @DisplayName("사진이 없는 지도를 지워도 성공하고 파일은 건드리지 않는다")
    void 사진이_없는_지도를_지워도_성공한다() {
        Map map = mapWithThumbnail(null);
        given(mapParticipationRepository.findByMapIdAndUserId(MAP_ID, USER_ID)).willReturn(Optional.of(
                MapParticipation.builder().map(map).user(user).role(MapRole.OWNER).authority(MapAuthority.ALL).build()));

        mapService.deleteMap(MAP_ID);

        verify(mapRepository).delete(map);
        verifyNoInteractions(fileService);
    }

    private static void 완료_알림(int status) {
        List<TransactionSynchronization> synchronizations = TransactionSynchronizationManager.getSynchronizations();
        Assertions.assertFalse(synchronizations.isEmpty(), "커밋 뒤 처리가 등록되어야 한다");
        synchronizations.forEach(s -> s.afterCompletion(status));
    }
}
