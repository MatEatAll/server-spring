package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MarkerExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.Marker;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.FoodType;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.MarkerRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.domain.dto.projection.MapWithParticipationDto;
import com.eatall.backend.domain.dto.projection.MarkerWithParticipationDto;
import com.eatall.backend.service.validator.MapValidator;
import com.eatall.backend.web.dto.markerdto.MarkerRequestDTO;
import com.eatall.backend.web.dto.markerdto.MarkerResponseDTO;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Collections;
import java.util.Optional;
import jakarta.validation.Validation;
import jakarta.validation.Validator;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class 마커_테스트 {

        @InjectMocks
        private MarkerService markerService;

        @Mock
        private UserRepository userRepository;

        @Mock
        private MapRepository mapRepository;

        @Mock
        private MarkerRepository markerRepository;

        @Mock
        private MapParticipationRepository mapParticipationRepository;

        @Mock
        private MapValidator mapValidator;

        @Mock
        private FcmService fcmService;

        private User normalUser;
        private Map testMap;

        @BeforeEach
        void setUp() {
                normalUser = User.builder()
                                .id(1L)
                                .nickname("userTest")
                                .roleName(RoleType.ROLE_USER)
                                .build();

                testMap = Map.builder()
                                .title("테스트 지도")
                                .build();
        }

        private void setAuthenticatedUserId(Long userId) {
                SecurityContext context = SecurityContextHolder.createEmptyContext();

                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(
                                userId,
                                null,
                                Collections.emptyList()
                        );

                context.setAuthentication(auth);
                SecurityContextHolder.setContext(context);
        }

        @DisplayName("정상 마커 생성 테스트")
        @Test
        void 실제_마커_생성_테스트() {
                // given
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("치킨집")
                                .category(FoodType.CHICKEN)
                                .roadAddress("서울시 강남구")
                                .mapx(1234567L)
                                .mapy(7654321L)
                                .build();

                MapParticipation participation = MapParticipation.builder()
                                .user(normalUser)
                                .map(testMap)
                                .authority(MapAuthority.ALL) // 권한 있음
                                .build();

                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(mapId, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(testMap, participation)));
                given(markerRepository.existsActiveByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(false);

                // when
                MarkerResponseDTO.Create responseDto = markerService.createMarker(requestDto);

                // then
                Assertions.assertNotNull(responseDto);
                verify(markerRepository, times(1)).save(any(Marker.class));
        }

        @DisplayName("마커 생성 알림에 data mapId를 넘긴다 (#177)")
        @Test
        void 마커_생성_알림_mapId_전달_테스트() {
                Long userId = 1L;
                Long mapId = 3L;
                setAuthenticatedUserId(userId);
                Map map = Map.builder().id(mapId).title("알림 지도").build();

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("치킨집")
                                .category(FoodType.CHICKEN)
                                .roadAddress("서울시 강남구")
                                .mapx(1234567L)
                                .mapy(7654321L)
                                .build();
                MapParticipation participation = MapParticipation.builder()
                                .user(normalUser)
                                .map(map)
                                .authority(MapAuthority.ALL)
                                .build();

                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(mapId, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(map, participation)));
                given(markerRepository.existsActiveByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(false);

                markerService.createMarker(requestDto);

                verify(fcmService).sendToMapMembers(
                                eq(NotificationType.MARKER_CREATED),
                                eq(mapId),
                                eq(userId),
                                eq("userTest"),
                                eq("알림 지도"),
                                any(),
                                eq(java.util.Map.of("mapId", "3")));
        }

        @DisplayName("중복 마커 생성 방지 예외 테스트")
        @Test
        void 중복_마커_생성_방지_테스트() {
                // given
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("다른 이름의 치킨집")
                                .category(FoodType.CHICKEN)
                                .roadAddress("서울시 강남구") // 같은 주소
                                .mapx(1234567L)
                                .mapy(7654321L)
                                .build();

                MapParticipation participation = MapParticipation.builder()
                                .user(normalUser)
                                .map(testMap)
                                .authority(MapAuthority.ALL)
                                .build();

                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(mapId, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(testMap, participation)));

                // Mocking: 동일한 주소에 이미 마커가 존재함
                given(markerRepository.existsActiveByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(true);

                // when & then
                MarkerExceptionHandler exception = Assertions.assertThrows(MarkerExceptionHandler.class, () -> {
                        markerService.createMarker(requestDto);
                });

                // ErrorStatus.MARKER_DUPLICATE 검증
                Assertions.assertNotNull(exception);
        }

        @DisplayName("지도에 소속되지 않은 사용자의 마커 생성 예외 테스트")
        @Test
        void 참여하지않은_사용자_마커_생성_테스트() {
                // given

                Long userId = 1L;
                setAuthenticatedUserId(userId);

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(testMap.getId())
                                .title("치킨집")
                                .roadAddress("서울시 강남구")
                                .build();

                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(testMap.getId(), userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(testMap, null)));
                org.mockito.Mockito.doThrow(new com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_NOT_FOUND))
                        .when(mapValidator).validateMapParticipation(null);

                // when & then
                com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler exception = Assertions.assertThrows(com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler.class, () -> {
                        markerService.createMarker(requestDto);
                });

                Assertions.assertEquals(ErrorStatus.MAP_PARTICIPATION_NOT_FOUND.getReason().getCode(),
                                exception.getErrorReason().getCode());
        }

        @Test
        @DisplayName("마커 분기 로직 - 리뷰 개수에 따른 하드/소프트 삭제 분기 (소프트 삭제)")
        void deleteMarker_SoftDelete() {
                // given
                setAuthenticatedUserId(1L);

                given(userRepository.findById(1L)).willReturn(Optional.of(normalUser));
                Marker marker = spy(Marker.builder().id(10L).map(testMap).user(normalUser).isDeleted(false).build());
                MapParticipation participation = MapParticipation.builder().authority(MapAuthority.ALL).build();
                given(markerRepository.findActiveByIdWithUserParticipation(10L, 1L)).willReturn(Optional.of(new MarkerWithParticipationDto(marker, participation)));
                given(markerRepository.countReviewsByMarkerId(10L)).willReturn(5L); // 리뷰 존재

                // when
                markerService.deleteMarker(10L);

                // then
                verify(marker, times(1)).softDelete();
                verify(markerRepository, never()).delete(any());
        }

        @Test
        @DisplayName("마커 분기 로직 - 리뷰 개수에 따른 하드/소프트 삭제 분기 (하드 삭제)")
        void deleteMarker_HardDelete() {
                // given
                setAuthenticatedUserId(1L);
                given(userRepository.findById(1L)).willReturn(Optional.of(normalUser));
                Marker marker = Marker.builder().id(10L).map(testMap).user(normalUser).isDeleted(false).build();
                MapParticipation participation = MapParticipation.builder().authority(MapAuthority.ALL).build();
                given(markerRepository.findActiveByIdWithUserParticipation(10L, 1L)).willReturn(Optional.of(new MarkerWithParticipationDto(marker, participation)));
                given(markerRepository.countReviewsByMarkerId(10L)).willReturn(0L); // 리뷰 없음

                // when
                markerService.deleteMarker(10L);

                // then
                verify(markerRepository, times(1)).delete(marker);
        }

        // ===== #153 도로명 주소가 없는 장소는 지번 주소로 마커 생성 =====

        @DisplayName("도로명 주소가 비어 있으면 지번 주소로 마커를 만들고 중복 검사도 지번 주소로 한다")
        @Test
        void 도로명_주소_없는_장소_마커_생성_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("한국맥도날드")
                                .category(FoodType.CHICKEN)
                                .roadAddress("")
                                .address("서울특별시 종로구 종로1가")
                                .mapx(1269796830L)
                                .mapy(375704149L)
                                .build();

                MapParticipation participation = MapParticipation.builder()
                                .user(normalUser)
                                .map(testMap)
                                .authority(MapAuthority.ALL)
                                .build();

                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(mapId, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(testMap, participation)));
                given(markerRepository.existsActiveByMapIdAndRoadAddress(mapId, "서울특별시 종로구 종로1가"))
                                .willReturn(false);

                markerService.createMarker(requestDto);

                ArgumentCaptor<Marker> saved = ArgumentCaptor.forClass(Marker.class);
                verify(markerRepository, times(1)).save(saved.capture());
                Assertions.assertEquals("서울특별시 종로구 종로1가", saved.getValue().getRoadAddress());
        }

        @DisplayName("마커 생성 요청은 도로명·지번 주소 중 하나만 있으면 검증을 통과하고, 둘 다 없으면 실패한다")
        @Test
        void 마커_주소_검증_테스트() {
                Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

                MarkerRequestDTO.Create jibunOnly = MarkerRequestDTO.Create.builder()
                                .mapId(1L).title("한국맥도날드").category(FoodType.CHICKEN)
                                .roadAddress("").address("서울특별시 종로구 종로1가")
                                .mapx(1L).mapy(1L).build();
                MarkerRequestDTO.Create noAddress = MarkerRequestDTO.Create.builder()
                                .mapId(1L).title("한국맥도날드").category(FoodType.CHICKEN)
                                .roadAddress(" ").address("")
                                .mapx(1L).mapy(1L).build();

                Assertions.assertTrue(validator.validate(jibunOnly).isEmpty());
                Assertions.assertFalse(validator.validate(noAddress).isEmpty());
                Assertions.assertEquals("서울특별시 종로구 종로1가", jibunOnly.getMarkerAddress());
        }
}
