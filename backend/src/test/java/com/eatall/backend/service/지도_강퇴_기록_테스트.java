package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.MapParticipationExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.MapAuthority;
import com.eatall.backend.domain.enums.MapRole;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.mapping.MapMemberBan;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapMemberBanRepository;
import com.eatall.backend.repository.MapRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.mapdto.MapRequestDTO;
import com.eatall.backend.web.dto.mapdto.MapResponseDTO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * #201 강퇴 기록: 강퇴하면 남기고, 소유자가 다시 받아들이면(초대·참여 요청 수락) 지운다.
 * 강퇴·수락 규칙 자체는 MapService가 그대로 맡는다(기존 지도_테스트·참여_요청_테스트).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("지도 강퇴 기록 (#201)")
class 지도_강퇴_기록_테스트 {

    private static final Long MAP_ID = 100L;

    @InjectMocks
    private MapMemberBanService service;

    @Mock
    private MapService mapService;
    @Mock
    private MapMemberBanRepository mapMemberBanRepository;
    @Mock
    private MapRepository mapRepository;
    @Mock
    private UserRepository userRepository;

    private final Map map = Map.builder().id(MAP_ID).title("성수 맛집").description("설명").default_authority(MapAuthority.READ).build();
    private final User member = User.builder().id(2L).nickname("멤버").email("m@test.com").roleName(RoleType.ROLE_USER).build();

    @Test
    @DisplayName("강퇴하면 MapService 응답을 그대로 주고 강퇴된 사람마다(중복 id는 한 번) 강퇴 기록을 남긴다")
    void 강퇴하면_기록() {
        MapRequestDTO.RemoveMembers request = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L, 3L, 2L)).build();
        MapResponseDTO.RemoveMembers response = MapResponseDTO.RemoveMembers.builder().build();
        given(mapService.removeMembers(MAP_ID, request)).willReturn(response);
        given(mapMemberBanRepository.existsByMapIdAndUserId(anyLong(), anyLong())).willReturn(false);
        given(mapRepository.getReferenceById(MAP_ID)).willReturn(map);
        given(userRepository.getReferenceById(anyLong())).willAnswer(i -> User.builder().id(i.getArgument(0)).build());

        assertThat(service.removeMembers(MAP_ID, request)).isSameAs(response);

        ArgumentCaptor<MapMemberBan> saved = ArgumentCaptor.forClass(MapMemberBan.class);
        verify(mapMemberBanRepository, times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(b -> b.getUser().getId()).containsExactly(2L, 3L);
        assertThat(saved.getAllValues()).allMatch(b -> b.getMap() == map);
    }

    @Test
    @DisplayName("이미 강퇴 기록이 있으면 새로 넣지 않는다")
    void 이미_기록이_있으면_그대로() {
        MapRequestDTO.RemoveMembers request = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L)).build();
        given(mapService.removeMembers(MAP_ID, request)).willReturn(MapResponseDTO.RemoveMembers.builder().build());
        given(mapMemberBanRepository.existsByMapIdAndUserId(MAP_ID, 2L)).willReturn(true);

        service.removeMembers(MAP_ID, request);

        verify(mapMemberBanRepository, never()).save(any());
    }

    @Test
    @DisplayName("강퇴가 실패하면(예: 소유자 아님) 강퇴 기록을 남기지 않는다")
    void 강퇴_실패면_기록_없음() {
        MapRequestDTO.RemoveMembers request = MapRequestDTO.RemoveMembers.builder().userIds(List.of(2L)).build();
        given(mapService.removeMembers(MAP_ID, request)).willThrow(new MapParticipationExceptionHandler(ErrorStatus.MAP_NOT_OWNER));

        assertThatThrownBy(() -> service.removeMembers(MAP_ID, request)).isInstanceOf(MapParticipationExceptionHandler.class);
        verify(mapMemberBanRepository, never()).save(any());
    }

    @Test
    @DisplayName("초대·참여 요청을 수락해 다시 멤버가 되면 그 사람의 강퇴 기록을 지운다")
    void 수락하면_강퇴_기록_삭제() {
        given(mapService.acceptInvitation(31L)).willReturn(MapParticipation.builder()
                .map(map).user(member).role(MapRole.MEMBER).authority(MapAuthority.READ).build());

        service.acceptInvitation(31L);

        verify(mapMemberBanRepository).deleteByMapIdAndUserId(MAP_ID, member.getId());
    }

    @Test
    @DisplayName("수락이 실패하면 강퇴 기록을 지우지 않는다")
    void 수락_실패면_삭제_없음() {
        given(mapService.acceptInvitation(31L)).willThrow(new MapParticipationExceptionHandler(ErrorStatus.MAP_PARTICIPATION_ALREADY_EXISTS));

        assertThatThrownBy(() -> service.acceptInvitation(31L)).isInstanceOf(MapParticipationExceptionHandler.class);
        verify(mapMemberBanRepository, never()).deleteByMapIdAndUserId(anyLong(), anyLong());
    }
}
