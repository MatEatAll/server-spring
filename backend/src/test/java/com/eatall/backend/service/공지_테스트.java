package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.NoticeExceptionHandler;
import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.entity.NoticeChange;
import com.eatall.backend.domain.enums.NoticeChangeKind;
import com.eatall.backend.domain.enums.NoticeType;
import com.eatall.backend.repository.NoticeChangeRepository;
import com.eatall.backend.repository.NoticeRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.noticedto.NoticeRequestDTO;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * #199 공지사항: 앱 조회(목록·상세)와 관리자 작성·수정·삭제 서비스 로직
 */
@ExtendWith(MockitoExtension.class)
class 공지_테스트 {

    private static final Long ADMIN_ID = 1L;
    private static final Long USER_ID = 2L;

    @InjectMocks
    private NoticeService noticeService;

    @Mock
    private NoticeRepository noticeRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private NoticeChangeRepository noticeChangeRepository;
    @Mock
    private FileService fileService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @DisplayName("관리자는 공지를 작성한다 (제목 앞뒤 공백 제거, 본문 줄바꿈 보존)")
    @Test
    void 관리자_작성() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        given(noticeRepository.save(any(Notice.class))).willAnswer(invocation -> {
            Notice saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 12L);
            return saved;
        });

        NoticeResponseDTO.Detail result = noticeService.createNotice(upsert("  1월 정기 점검 안내  ", "안녕하세요.\n점검이 있습니다.\r\n\n감사합니다."));

        ArgumentCaptor<Notice> captor = ArgumentCaptor.forClass(Notice.class);
        verify(noticeRepository).save(captor.capture());
        assertThat(captor.getValue().getTitle()).isEqualTo("1월 정기 점검 안내");
        assertThat(captor.getValue().getContent()).isEqualTo("안녕하세요.\n점검이 있습니다.\r\n\n감사합니다.");
        assertThat(captor.getValue().getDeletedAt()).isNull();
        assertThat(result.getNoticeId()).isEqualTo(12L);
        assertThat(result.getTitle()).isEqualTo("1월 정기 점검 안내");
        assertThat(result.getContent()).isEqualTo("안녕하세요.\n점검이 있습니다.\r\n\n감사합니다.");
    }

    @DisplayName("일반 사용자는 공지를 작성할 수 없다 (NOTICE403-1, 저장하지 않음)")
    @Test
    void 일반_사용자_작성_거절() {
        loginAs(USER_ID, RoleType.ROLE_USER);

        assertNoticeError(() -> noticeService.createNotice(upsert("제목", "본문")), ErrorStatus.NOTICE_ADMIN_ONLY);
        verify(noticeRepository, never()).save(any());
    }

    @DisplayName("일반 사용자는 공지를 수정할 수 없다 (NOTICE403-1, 공지 저장소를 조회하지도 않음)")
    @Test
    void 일반_사용자_수정_거절() {
        loginAs(USER_ID, RoleType.ROLE_USER);

        assertNoticeError(() -> noticeService.updateNotice(999L, upsert("제목", "본문")), ErrorStatus.NOTICE_ADMIN_ONLY);
        verifyNoInteractions(noticeRepository);
    }

    @DisplayName("일반 사용자는 공지를 삭제할 수 없다 (NOTICE403-1, deletedAt 그대로)")
    @Test
    void 일반_사용자_삭제_거절() {
        loginAs(USER_ID, RoleType.ROLE_USER);
        Notice notice = notice(12L, "제목", "본문");

        assertNoticeError(() -> noticeService.deleteNotice(12L), ErrorStatus.NOTICE_ADMIN_ONLY);
        assertThat(notice.getDeletedAt()).isNull();
        verifyNoInteractions(noticeRepository);
    }

    @DisplayName("DB에 없는 사용자 토큰으로는 작성할 수 없다 (NOTICE403-1)")
    @Test
    void 없는_사용자_작성_거절() {
        setAuthenticatedUserId(77L);
        given(userRepository.findById(77L)).willReturn(Optional.empty());

        assertNoticeError(() -> noticeService.createNotice(upsert("제목", "본문")), ErrorStatus.NOTICE_ADMIN_ONLY);
        verifyNoInteractions(noticeRepository);
    }

    @DisplayName("관리자가 없는 공지를 수정하면 NOTICE404-1")
    @Test
    void 없는_공지_수정() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        given(noticeRepository.findByIdAndDeletedAtIsNull(999L)).willReturn(Optional.empty());

        assertNoticeError(() -> noticeService.updateNotice(999L, upsert("제목", "본문")), ErrorStatus.NOTICE_NOT_FOUND);
    }

    @DisplayName("관리자가 이미 지운 공지를 수정·삭제하면 NOTICE404-1 (지운 공지는 조회되지 않음)")
    @Test
    void 지운_공지_수정_삭제() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.empty());

        assertNoticeError(() -> noticeService.updateNotice(12L, upsert("제목", "본문")), ErrorStatus.NOTICE_NOT_FOUND);
        assertNoticeError(() -> noticeService.deleteNotice(12L), ErrorStatus.NOTICE_NOT_FOUND);
        verify(noticeRepository, never()).findById(anyLong());
    }

    @DisplayName("관리자가 공지를 삭제하면 deletedAt이 채워진다 (소프트 삭제)")
    @Test
    void 관리자_삭제() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        Notice notice = notice(12L, "제목", "본문");
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.of(notice));

        NoticeResponseDTO.Deleted result = noticeService.deleteNotice(12L);

        assertThat(result.getNoticeId()).isEqualTo(12L);
        assertThat(notice.getDeletedAt()).isNotNull();
        verify(noticeRepository, never()).delete(any());
    }

    @DisplayName("관리자가 공지를 수정하면 제목·본문을 바꾸고 바뀐 값으로 응답한다")
    @Test
    void 관리자_수정() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        Notice notice = notice(12L, "옛 제목", "옛 본문");
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.of(notice));
        given(noticeRepository.saveAndFlush(notice)).willReturn(notice);

        NoticeResponseDTO.Detail result = noticeService.updateNotice(12L, upsert(" 새 제목 ", "새\n본문"));

        assertThat(notice.getTitle()).isEqualTo("새 제목");
        assertThat(notice.getContent()).isEqualTo("새\n본문");
        assertThat(result.getTitle()).isEqualTo("새 제목");
        assertThat(result.getContent()).isEqualTo("새\n본문");
        verify(noticeRepository).saveAndFlush(notice);
    }

    @DisplayName("상세 조회는 줄바꿈이 있는 본문을 그대로 준다")
    @Test
    void 상세_줄바꿈_보존() {
        setAuthenticatedUserId(USER_ID);
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 29, 10, 0, 0);
        Notice notice = notice(12L, "제목", "a\nb\r\nc");
        ReflectionTestUtils.setField(notice, "createdAt", createdAt);
        ReflectionTestUtils.setField(notice, "updatedAt", createdAt.plusMinutes(5));
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.of(notice));

        NoticeResponseDTO.Detail result = noticeService.getNotice(12L);

        assertThat(result.getNoticeId()).isEqualTo(12L);
        assertThat(result.getContent()).isEqualTo("a\nb\r\nc");
        assertThat(result.getCreatedAt()).isEqualTo(createdAt);
        assertThat(result.getUpdatedAt()).isEqualTo(createdAt.plusMinutes(5));
    }

    @DisplayName("지운 공지의 상세 조회는 NOTICE404-1")
    @Test
    void 지운_공지_상세() {
        setAuthenticatedUserId(USER_ID);
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.empty());

        assertNoticeError(() -> noticeService.getNotice(12L), ErrorStatus.NOTICE_NOT_FOUND);
    }

    @DisplayName("목록은 최신순(createdAt DESC, id DESC) 고정 PageRequest로 조회한다")
    @Test
    void 목록_최신순_고정() {
        setAuthenticatedUserId(USER_ID);
        Notice newer = notice(12L, "새 글", "본문");
        Notice older = notice(11L, "옛 글", "본문");
        given(noticeRepository.findAllByDeletedAtIsNull(any(Pageable.class)))
                .willAnswer(invocation -> new PageImpl<>(List.of(newer, older), invocation.getArgument(0), 5));

        NoticeResponseDTO.NoticeList result = noticeService.getNotices(1, 2);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(noticeRepository).findAllByDeletedAtIsNull(captor.capture());
        Pageable pageable = captor.getValue();
        assertThat(pageable.getPageNumber()).isEqualTo(1);
        assertThat(pageable.getPageSize()).isEqualTo(2);
        assertThat(pageable.getSort()).isEqualTo(Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        assertThat(result.getNotices()).extracting(NoticeResponseDTO.Summary::getNoticeId).containsExactly(12L, 11L);
        assertThat(result.getPage()).isEqualTo(1);
        assertThat(result.getSize()).isEqualTo(2);
        assertThat(result.getTotalElements()).isEqualTo(5L);
        assertThat(result.getTotalPages()).isEqualTo(3);
        assertThat(result.isHasNext()).isTrue();
    }

    @DisplayName("목록 page·size 범위를 보정한다 (page 음수→0, size 1~50)")
    @Test
    void 목록_범위_보정() {
        setAuthenticatedUserId(USER_ID);
        given(noticeRepository.findAllByDeletedAtIsNull(any(Pageable.class)))
                .willAnswer(invocation -> Page.empty(invocation.getArgument(0)));

        noticeService.getNotices(-1, 0);
        noticeService.getNotices(0, 100);

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(noticeRepository, org.mockito.Mockito.times(2)).findAllByDeletedAtIsNull(captor.capture());
        assertThat(captor.getAllValues().get(0).getPageNumber()).isZero();
        assertThat(captor.getAllValues().get(0).getPageSize()).isEqualTo(1);
        assertThat(captor.getAllValues().get(1).getPageSize()).isEqualTo(50);
    }

    @DisplayName("글이 없으면 빈 목록을 준다 (오류 아님)")
    @Test
    void 빈_목록() {
        setAuthenticatedUserId(USER_ID);
        given(noticeRepository.findAllByDeletedAtIsNull(any(Pageable.class)))
                .willAnswer(invocation -> new PageImpl<>(Collections.emptyList(), invocation.getArgument(0), 0));

        NoticeResponseDTO.NoticeList result = noticeService.getNotices(0, 20);

        assertThat(result.getNotices()).isEmpty();
        assertThat(result.getTotalElements()).isZero();
        assertThat(result.getTotalPages()).isZero();
        assertThat(result.isHasNext()).isFalse();
    }

    // ---- #214 공지 종류·변화 목록·그림 ----

    @DisplayName("일반 사용자는 공지 그림을 올릴 수 없다 (NOTICE403-1, 파일을 저장하지 않음)")
    @Test
    void 일반_사용자_그림_올리기_거절() {
        loginAs(USER_ID, RoleType.ROLE_USER);

        assertNoticeError(() -> noticeService.uploadImage(null), ErrorStatus.NOTICE_ADMIN_ONLY);
        verifyNoInteractions(fileService);
    }

    @DisplayName("UPDATE 저장: text·note·appVersion 앞뒤 공백 제거, 빈 note·appVersion은 null, content null은 빈 문자열, 빈 제목은 첫 변화 text")
    @Test
    void 업데이트_저장_값_정리() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        given(fileService.isStoredNoticeImageUrl("/img/notice_a.png")).willReturn(true);
        given(noticeRepository.save(any(Notice.class))).willAnswer(invocation -> invocation.getArgument(0));
        NoticeRequestDTO.Upsert request = upsert(null, null);
        request.setType("UPDATE");
        request.setAppVersion("   ");
        request.setChanges(List.of(
                change("NEW", "  첫 변화 ", "   ", "/img/notice_a.png", null),
                change("FIXED", "둘째", " 덧붙임 ", null, null)));

        NoticeResponseDTO.Detail result = noticeService.createNotice(request);

        ArgumentCaptor<Notice> captor = ArgumentCaptor.forClass(Notice.class);
        verify(noticeRepository).save(captor.capture());
        Notice saved = captor.getValue();
        assertThat(saved.getType()).isEqualTo(NoticeType.UPDATE);
        assertThat(saved.getTitle()).isEqualTo("첫 변화");
        assertThat(saved.getContent()).isEmpty();
        assertThat(saved.getAppVersion()).isNull();
        assertThat(saved.getChanges()).extracting(NoticeChange::getSortOrder).containsExactly(0, 1);
        assertThat(saved.getChanges()).extracting(NoticeChange::getText).containsExactly("첫 변화", "둘째");
        assertThat(saved.getChanges()).extracting(NoticeChange::getNote).containsExactly(null, "덧붙임");
        assertThat(saved.getChanges()).extracting(NoticeChange::getKind).containsExactly(NoticeChangeKind.NEW, NoticeChangeKind.FIXED);
        assertThat(result.getType()).isEqualTo(NoticeType.UPDATE);
        assertThat(result.getContent()).isEmpty();
        assertThat(result.getChanges()).hasSize(2);
    }

    @DisplayName("수정 때 빠진 공지 그림만 지우고, 남긴 그림·다른 공지가 쓰는 그림·notice_ 아닌 주소는 지우지 않는다 (트랜잭션 없으면 바로)")
    @Test
    void 수정_때_빠진_그림만_지운다() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        Notice notice = notice(12L, "옛 제목", "");
        notice.update(NoticeType.UPDATE, "옛 제목", "", null);
        notice.replaceChanges(List.of(
                NoticeChange.builder().sortOrder(0).kind(NoticeChangeKind.NEW).text("a")
                        .imageUrl("/img/notice_keep.png").imageDarkUrl("/img/notice_drop.png").build(),
                NoticeChange.builder().sortOrder(1).kind(NoticeChangeKind.NEW).text("b")
                        .imageUrl("/img/notice_shared.png").imageDarkUrl("/img/legacy.png").build()));
        given(noticeRepository.findByIdAndDeletedAtIsNull(12L)).willReturn(Optional.of(notice));
        given(noticeRepository.saveAndFlush(notice)).willReturn(notice);
        given(fileService.isStoredNoticeImageUrl("/img/notice_keep.png")).willReturn(true);
        given(noticeChangeRepository.countImageReferences("/img/notice_shared.png")).willReturn(1L);
        given(noticeChangeRepository.countImageReferences("/img/notice_drop.png")).willReturn(0L);
        NoticeRequestDTO.Upsert request = upsert("새 제목", null);
        request.setType("UPDATE");
        request.setChanges(List.of(change("NEW", "a", null, "/img/notice_keep.png", null)));

        noticeService.updateNotice(12L, request);

        verify(fileService).deleteFile("/img/notice_drop.png");
        verify(fileService, never()).deleteFile("/img/notice_keep.png");
        verify(fileService, never()).deleteFile("/img/notice_shared.png");
        verify(fileService, never()).deleteFile("/img/legacy.png");
        assertThat(notice.getChanges()).hasSize(1);
        assertThat(notice.getTitle()).isEqualTo("새 제목");
    }

    @DisplayName("그림 주소 검사에 실패하면 NOTICE400-1이고 저장하지 않는다")
    @Test
    void 그림_주소_검사_실패() {
        loginAs(ADMIN_ID, RoleType.ROLE_ADMIN);
        given(fileService.isStoredNoticeImageUrl(anyString())).willReturn(false);
        NoticeRequestDTO.Upsert request = upsert(null, null);
        request.setType("UPDATE");
        request.setChanges(List.of(change("NEW", "a", null, null, "https://example.com/x.png")));

        assertNoticeError(() -> noticeService.createNotice(request), ErrorStatus.NOTICE_IMAGE_URL_INVALID);
        verify(noticeRepository, never()).save(any());
    }

    @DisplayName("목록 changeCount는 페이지 안 공지 id로 한 번에 센다 (변화 없는 공지는 0, type null은 NOTICE)")
    @Test
    void 목록_변화_개수_묶음_집계() {
        setAuthenticatedUserId(USER_ID);
        Notice update = notice(12L, "업데이트", "");
        update.update(NoticeType.UPDATE, "업데이트", "", "1.4.0");
        Notice legacy = notice(11L, "옛 공지", "본문");
        given(noticeRepository.findAllByDeletedAtIsNull(any(Pageable.class)))
                .willAnswer(invocation -> new PageImpl<>(List.of(update, legacy), invocation.getArgument(0), 2));
        given(noticeChangeRepository.countByNoticeIds(List.of(12L, 11L)))
                .willReturn(List.<Object[]>of(new Object[]{12L, 3L}));

        NoticeResponseDTO.NoticeList result = noticeService.getNotices(0, 20);

        assertThat(result.getNotices()).extracting(NoticeResponseDTO.Summary::getType).containsExactly(NoticeType.UPDATE, NoticeType.NOTICE);
        assertThat(result.getNotices()).extracting(NoticeResponseDTO.Summary::getChangeCount).containsExactly(3, 0);
        assertThat(result.getNotices()).extracting(NoticeResponseDTO.Summary::getAppVersion).containsExactly("1.4.0", null);
        verify(noticeChangeRepository).countByNoticeIds(List.of(12L, 11L));
    }

    private NoticeRequestDTO.Change change(String kind, String text, String note, String imageUrl, String imageDarkUrl) {
        NoticeRequestDTO.Change change = new NoticeRequestDTO.Change();
        change.setKind(kind);
        change.setText(text);
        change.setNote(note);
        change.setImageUrl(imageUrl);
        change.setImageDarkUrl(imageDarkUrl);
        return change;
    }

    private void assertNoticeError(org.assertj.core.api.ThrowableAssert.ThrowingCallable call, ErrorStatus expected) {
        assertThatThrownBy(call)
                .isInstanceOf(NoticeExceptionHandler.class)
                .satisfies(e -> assertThat(((NoticeExceptionHandler) e).getErrorReason().getCode()).isEqualTo(expected.getCode()));
    }

    private void loginAs(Long userId, RoleType role) {
        setAuthenticatedUserId(userId);
        given(userRepository.findById(userId)).willReturn(Optional.of(
                User.builder().id(userId).nickname("u" + userId).roleName(role).build()));
    }

    private NoticeRequestDTO.Upsert upsert(String title, String content) {
        NoticeRequestDTO.Upsert request = new NoticeRequestDTO.Upsert();
        request.setTitle(title);
        request.setContent(content);
        return request;
    }

    private Notice notice(Long id, String title, String content) {
        Notice notice = Notice.builder().title(title).content(content).build();
        ReflectionTestUtils.setField(notice, "id", id);
        return notice;
    }

    private void setAuthenticatedUserId(Long userId) {
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(userId.toString(), null, Collections.emptyList()));
        SecurityContextHolder.setContext(context);
    }
}
