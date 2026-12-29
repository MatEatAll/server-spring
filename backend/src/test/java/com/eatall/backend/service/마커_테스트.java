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
import java.util.List;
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
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(List.of());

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
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(List.of());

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

                // Mocking: 동일한 주소에 같은 이름의 활성 마커가 이미 존재함 (#196: 중복 기준 주소 + 이름)
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, requestDto.getRoadAddress()))
                                .willReturn(List.of("다른 이름의 치킨집"));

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
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "서울특별시 종로구 종로1가"))
                                .willReturn(List.of());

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

        // ===== #189 마커 등록 이름·주소의 HTML 문자를 한 번 풀어서 저장 =====

        private void givenMarkerCreatable(Long userId, Long mapId) {
                MapParticipation participation = MapParticipation.builder()
                                .user(normalUser)
                                .map(testMap)
                                .authority(MapAuthority.ALL)
                                .build();
                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(mapRepository.findByIdWithUserParticipation(mapId, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(testMap, participation)));
        }

        @DisplayName("마커 등록 이름·도로명 주소의 &amp; 등은 풀어서 저장하고 중복 검사도 푼 주소로 한다 (#189)")
        @Test
        void 마커_등록_HTML_문자_풀어서_저장_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);
                givenMarkerCreatable(userId, mapId);
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "부산광역시 부산진구 A&B로 1"))
                                .willReturn(List.of());

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("EU 피자&amp;파스타 &#39;서면&apos;본점")
                                .category(FoodType.WESTERN)
                                .roadAddress(" 부산광역시 부산진구 A&amp;B로 1 ")
                                .mapx(1290590000L)
                                .mapy(351550000L)
                                .build();

                MarkerResponseDTO.Create response = markerService.createMarker(requestDto);

                ArgumentCaptor<Marker> saved = ArgumentCaptor.forClass(Marker.class);
                verify(markerRepository, times(1)).save(saved.capture());
                Assertions.assertEquals("EU 피자&파스타 '서면'본점", saved.getValue().getName());
                Assertions.assertEquals("부산광역시 부산진구 A&B로 1", saved.getValue().getRoadAddress());
                Assertions.assertEquals("EU 피자&파스타 '서면'본점", response.getName());
        }

        @DisplayName("마커 등록 지번 주소(도로명 없음)의 HTML 문자도 풀고, 이미 &인 이름은 그대로 저장한다 (#189)")
        @Test
        void 마커_등록_지번_주소_HTML_문자_두번_풀지_않음_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);
                givenMarkerCreatable(userId, mapId);
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "서울특별시 A&B동 1-2"))
                                .willReturn(List.of());

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId)
                                .title("EU 피자&파스타 서면본점")
                                .category(FoodType.WESTERN)
                                .roadAddress("")
                                .address("서울특별시 A&amp;B동 1-2")
                                .mapx(1L)
                                .mapy(1L)
                                .build();

                markerService.createMarker(requestDto);

                ArgumentCaptor<Marker> saved = ArgumentCaptor.forClass(Marker.class);
                verify(markerRepository, times(1)).save(saved.capture());
                Assertions.assertEquals("EU 피자&파스타 서면본점", saved.getValue().getName());
                Assertions.assertEquals("서울특별시 A&B동 1-2", saved.getValue().getRoadAddress());
        }

        @DisplayName("이미 같은 주소(&로 저장)의 마커가 있으면 &amp;로 온 등록 요청도 중복으로 막는다 (#189)")
        @Test
        void 마커_등록_HTML_문자_주소_중복_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);
                givenMarkerCreatable(userId, mapId);
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "서울 A&B로 1"))
                                .willReturn(List.of("가게"));

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId).title("가게").category(FoodType.WESTERN)
                                .roadAddress("서울 A&amp;B로 1").mapx(1L).mapy(1L).build();

                MarkerExceptionHandler ex = Assertions.assertThrows(MarkerExceptionHandler.class,
                                () -> markerService.createMarker(requestDto));
                Assertions.assertEquals(ErrorStatus.MARKER_DUPLICATE.getReason().getCode(),
                                ex.getErrorReason().getCode());
                verify(markerRepository, never()).save(any(Marker.class));
        }

        @DisplayName("마커 중복 체크 API용 검사는 주소의 HTML 문자를 풀고 앞뒤 공백을 지운 값으로 찾는다 (#189)")
        @Test
        void 마커_중복_체크_주소_HTML_문자_풀기_테스트() {
                given(markerRepository.existsActiveByMapIdAndRoadAddress(1L, "서울 A&B로 1")).willReturn(true);

                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, " 서울 A&amp;B로 1 "));
                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, "서울 A&B로 1"));
        }

        // ===== #196 중복 기준: 같은 지도 + 같은 주소 + 맞춘 이름 =====

        @DisplayName("같은 주소에 다른 이름의 활성 마커만 있으면 등록에 성공한다 (#196)")
        @Test
        void 같은_주소_다른_이름_등록_성공_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);
                givenMarkerCreatable(userId, mapId);
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "서울 중구 남대문로 81"))
                                .willReturn(List.of("스타벅스 롯데백화점점", "Cafe ABC"));

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId).title("투썸플레이스 롯데백화점점").category(FoodType.WESTERN)
                                .roadAddress("서울 중구 남대문로 81").mapx(1L).mapy(1L).build();

                markerService.createMarker(requestDto);

                ArgumentCaptor<Marker> saved = ArgumentCaptor.forClass(Marker.class);
                verify(markerRepository, times(1)).save(saved.capture());
                Assertions.assertEquals("투썸플레이스 롯데백화점점", saved.getValue().getName());
                verify(markerRepository, never()).existsActiveByMapIdAndRoadAddress(any(), any());
        }

        @DisplayName("같은 주소에서 띄어쓰기·대소문자·&amp;만 다른 이름은 MARKER400-2로 막고 저장하지 않는다 (#196)")
        @Test
        void 같은_주소_맞춘_이름_같으면_거절_테스트() {
                Long userId = 1L;
                Long mapId = 1L;
                setAuthenticatedUserId(userId);
                givenMarkerCreatable(userId, mapId);
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(mapId, "서울 중구 남대문로 81"))
                                .willReturn(List.of("피자&amp;파스타 CAFE"));

                MarkerRequestDTO.Create requestDto = MarkerRequestDTO.Create.builder()
                                .mapId(mapId).title(" 피자 &amp; 파스타 cafe").category(FoodType.WESTERN)
                                .roadAddress("서울 중구 남대문로 81").mapx(1L).mapy(1L).build();

                MarkerExceptionHandler ex = Assertions.assertThrows(MarkerExceptionHandler.class,
                                () -> markerService.createMarker(requestDto));
                Assertions.assertEquals(ErrorStatus.MARKER_DUPLICATE.getReason().getCode(),
                                ex.getErrorReason().getCode());
                verify(markerRepository, never()).save(any(Marker.class));
        }

        private Marker givenRestorableMarker(Long userId, String name, String roadAddress) {
                Map map = Map.builder().id(7L).title("복구 지도").build();
                Marker marker = Marker.builder().id(20L).map(map).user(normalUser)
                                .name(name).roadAddress(roadAddress).isDeleted(false).build();
                marker.softDelete();
                MapParticipation participation = MapParticipation.builder().authority(MapAuthority.ALL).build();
                given(userRepository.findById(userId)).willReturn(Optional.of(normalUser));
                given(markerRepository.findById(20L)).willReturn(Optional.of(marker));
                given(mapRepository.findByIdWithUserParticipation(7L, userId))
                                .willReturn(Optional.of(new MapWithParticipationDto(map, participation)));
                return marker;
        }

        @DisplayName("되돌리기: 같은 주소에 다른 이름의 활성 마커가 있어도 성공한다 (#196)")
        @Test
        void 같은_주소_다른_이름_활성_있어도_되돌리기_성공_테스트() {
                setAuthenticatedUserId(1L);
                Marker marker = givenRestorableMarker(1L, "스타벅스 롯데백화점점", "서울 중구 남대문로 81");
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(7L, "서울 중구 남대문로 81"))
                                .willReturn(List.of("투썸플레이스 롯데백화점점"));

                markerService.restoreMarker(20L);

                Assertions.assertFalse(marker.getIsDeleted());
        }

        @DisplayName("되돌리기: 같은 주소에 맞춘 이름이 같은 활성 마커가 있으면 MARKER400-5 (#196)")
        @Test
        void 같은_주소_같은_이름_활성_있으면_되돌리기_거절_테스트() {
                setAuthenticatedUserId(1L);
                Marker marker = givenRestorableMarker(1L, "스타벅스 롯데점", "서울 중구 남대문로 81");
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(7L, "서울 중구 남대문로 81"))
                                .willReturn(List.of("스타벅스롯데점"));

                MarkerExceptionHandler ex = Assertions.assertThrows(MarkerExceptionHandler.class,
                                () -> markerService.restoreMarker(20L));
                Assertions.assertEquals(ErrorStatus.MARKER_RESTORE_DUPLICATE_ADDRESS.getReason().getCode(),
                                ex.getErrorReason().getCode());
                Assertions.assertTrue(marker.getIsDeleted());
        }

        @DisplayName("중복 체크 API: name이 없거나 비면 지금처럼 주소만 보는 쿼리를 쓴다 (#196)")
        @Test
        void 마커_중복_체크_이름_없으면_주소만_테스트() {
                given(markerRepository.existsActiveByMapIdAndRoadAddress(1L, "서울 A&B로 1")).willReturn(true);

                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, " 서울 A&amp;B로 1 ", null));
                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, "서울 A&B로 1", ""));
                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, "서울 A&B로 1", " \t "));
                verify(markerRepository, never()).findActiveNamesByMapIdAndRoadAddress(any(), any());
        }

        @DisplayName("중복 체크 API: name이 있으면 등록과 같은 기준(주소 + 맞춘 이름)으로 본다 (#196)")
        @Test
        void 마커_중복_체크_이름_있으면_주소와_이름_테스트() {
                given(markerRepository.findActiveNamesByMapIdAndRoadAddress(1L, "서울 A&B로 1"))
                                .willReturn(List.of("Cafe ABC"));

                Assertions.assertTrue(markerService.isDuplicatedMarkerAddress(1L, " 서울 A&amp;B로 1 ", "cafe abc"));
                Assertions.assertFalse(markerService.isDuplicatedMarkerAddress(1L, "서울 A&B로 1", "카페 에이비씨"));
                verify(markerRepository, never()).existsActiveByMapIdAndRoadAddress(any(), any());
        }
}
