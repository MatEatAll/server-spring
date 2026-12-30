package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.NoticeExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.NoticeConverter;
import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.NoticeRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.noticedto.NoticeRequestDTO;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 공지사항 (#199).
 * 조회는 로그인한 누구나, 작성·수정·삭제는 관리자(DB 역할 ROLE_ADMIN)만.
 * /api/admin/** 는 Security에서 로그인만 확인하므로, 쓰기 메서드는 반드시 맨 앞에서 validateAdmin()을 부른다.
 */
@Service
@RequiredArgsConstructor
@Transactional
public class NoticeService {

    static final int MAX_PAGE_SIZE = 50;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final NoticeRepository noticeRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public NoticeResponseDTO.NoticeList getNotices(int page, int size) {
        AuthenticationUtil.getAuthenticatedUserId();
        int safePage = Math.max(page, 0);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        return NoticeConverter.toNoticeList(
                noticeRepository.findAllByDeletedAtIsNull(PageRequest.of(safePage, safeSize, NEWEST_FIRST)));
    }

    @Transactional(readOnly = true)
    public NoticeResponseDTO.Detail getNotice(Long noticeId) {
        AuthenticationUtil.getAuthenticatedUserId();
        return NoticeConverter.toDetail(getActiveNotice(noticeId));
    }

    public NoticeResponseDTO.Detail createNotice(NoticeRequestDTO.Upsert request) {
        validateAdmin();
        Notice notice = Notice.builder()
                .title(request.getTitle().strip())
                .content(request.getContent())
                .build();
        return NoticeConverter.toDetail(noticeRepository.save(notice));
    }

    public NoticeResponseDTO.Detail updateNotice(Long noticeId, NoticeRequestDTO.Upsert request) {
        validateAdmin();
        Notice notice = getActiveNotice(noticeId);
        notice.update(request.getTitle().strip(), request.getContent());
        // 응답의 updatedAt이 새 값이 되도록 응답을 만들기 전에 flush한다 (@LastModifiedDate는 flush 때 채워짐)
        return NoticeConverter.toDetail(noticeRepository.saveAndFlush(notice));
    }

    public NoticeResponseDTO.Deleted deleteNotice(Long noticeId) {
        validateAdmin();
        Notice notice = getActiveNotice(noticeId);
        notice.softDelete();
        return NoticeConverter.toDeleted(notice);
    }

    private Notice getActiveNotice(Long noticeId) {
        return noticeRepository.findByIdAndDeletedAtIsNull(noticeId)
                .orElseThrow(() -> new NoticeExceptionHandler(ErrorStatus.NOTICE_NOT_FOUND));
    }

    // 공지 저장소를 부르기 전에 확인한다 → 일반 사용자에게는 공지 존재 여부와 관계없이 NOTICE403-1
    private void validateAdmin() {
        Long userId = AuthenticationUtil.getAuthenticatedUserId();
        boolean admin = userRepository.findById(userId)
                .map(user -> RoleType.ROLE_ADMIN.equals(user.getRoleName()))
                .orElse(false);
        if (!admin) {
            throw new NoticeExceptionHandler(ErrorStatus.NOTICE_ADMIN_ONLY);
        }
    }
}
