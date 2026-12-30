package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.NoticeExceptionHandler;
import com.eatall.backend.config.auth.AuthenticationUtil;
import com.eatall.backend.converter.NoticeConverter;
import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.domain.entity.NoticeChange;
import com.eatall.backend.domain.enums.NoticeChangeKind;
import com.eatall.backend.domain.enums.NoticeType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.repository.NoticeChangeRepository;
import com.eatall.backend.repository.NoticeRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.web.dto.noticedto.NoticeRequestDTO;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 공지사항 (#199).
 * 조회는 로그인한 누구나, 작성·수정·삭제·그림 올리기는 관리자(DB 역할 ROLE_ADMIN)만.
 * /api/admin/** 는 Security에서 로그인만 확인하므로, 쓰기 메서드는 반드시 맨 앞에서 validateAdmin()을 부른다.
 * #214: 종류(UPDATE/NOTICE)·변화 목록·앱 버전·그림. 그림은 먼저 올리고(uploadImage) 받은 주소를 변화에 넣는다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class NoticeService {

    static final int MAX_PAGE_SIZE = 50;
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final NoticeRepository noticeRepository;
    private final UserRepository userRepository;
    private final NoticeChangeRepository noticeChangeRepository;
    private final FileService fileService;

    @Transactional(readOnly = true)
    public NoticeResponseDTO.NoticeList getNotices(int page, int size) {
        AuthenticationUtil.getAuthenticatedUserId();
        int safePage = Math.max(page, 0);
        int safeSize = Math.max(1, Math.min(size, MAX_PAGE_SIZE));
        Page<Notice> notices = noticeRepository.findAllByDeletedAtIsNull(PageRequest.of(safePage, safeSize, NEWEST_FIRST));
        return NoticeConverter.toNoticeList(notices, countChanges(notices.getContent()));
    }

    @Transactional(readOnly = true)
    public NoticeResponseDTO.Detail getNotice(Long noticeId) {
        AuthenticationUtil.getAuthenticatedUserId();
        return NoticeConverter.toDetail(getActiveNotice(noticeId));
    }

    public NoticeResponseDTO.Detail createNotice(NoticeRequestDTO.Upsert request) {
        validateAdmin();
        Prepared prepared = prepare(request);
        Notice notice = Notice.builder().build();
        notice.update(prepared.type(), prepared.title(), prepared.content(), prepared.appVersion());
        notice.replaceChanges(prepared.changes());
        return NoticeConverter.toDetail(noticeRepository.save(notice));
    }

    public NoticeResponseDTO.Detail updateNotice(Long noticeId, NoticeRequestDTO.Upsert request) {
        validateAdmin();
        Notice notice = getActiveNotice(noticeId);
        Prepared prepared = prepare(request);

        Set<String> oldImages = imageUrls(notice.getChanges());
        notice.update(prepared.type(), prepared.title(), prepared.content(), prepared.appVersion());
        notice.replaceChanges(prepared.changes());
        // 응답의 updatedAt이 새 값이 되도록 응답을 만들기 전에 flush한다 (@LastModifiedDate는 flush 때 채워짐)
        Notice saved = noticeRepository.saveAndFlush(notice);

        oldImages.removeAll(imageUrls(saved.getChanges()));
        deleteUnusedImagesAfterCommit(noticeId, oldImages);
        return NoticeConverter.toDetail(saved);
    }

    public NoticeResponseDTO.Deleted deleteNotice(Long noticeId) {
        validateAdmin();
        Notice notice = getActiveNotice(noticeId);
        notice.softDelete();
        return NoticeConverter.toDeleted(notice);
    }

    /** 공지 그림 한 장을 올리고 주소를 준다 (#214). 관리자 확인을 파일 저장보다 먼저 한다. */
    public NoticeResponseDTO.Image uploadImage(MultipartFile image) {
        validateAdmin();
        return NoticeConverter.toImage(fileService.saveNoticeImage(image));
    }

    // ---- 요청 정리·검증 ----

    private record Prepared(NoticeType type, String title, String content, String appVersion, List<NoticeChange> changes) {
    }

    /**
     * @Valid(형식·길이)는 Spring이 먼저 했다. 여기서는 종류별 규칙과 그림 주소를 보고 저장할 값을 만든다.
     * 순서: 종류별 변화 개수 → 제목·본문 → 그림 주소.
     */
    private Prepared prepare(NoticeRequestDTO.Upsert request) {
        NoticeType type = request.getType() == null ? NoticeType.NOTICE : NoticeType.valueOf(request.getType());
        List<NoticeRequestDTO.Change> requestChanges = request.getChanges() == null ? List.of() : request.getChanges();
        String appVersion = blankToNull(request.getAppVersion());

        if (type == NoticeType.NOTICE) {
            if (!requestChanges.isEmpty()) {
                throw new NoticeExceptionHandler(ErrorStatus.NOTICE_CHANGES_NOT_ALLOWED);
            }
            if (isBlank(request.getTitle())) {
                throw new NoticeExceptionHandler(ErrorStatus.NOTICE_TITLE_REQUIRED);
            }
            if (isBlank(request.getContent())) {
                throw new NoticeExceptionHandler(ErrorStatus.NOTICE_CONTENT_REQUIRED);
            }
            return new Prepared(type, request.getTitle().strip(), request.getContent(), appVersion, List.of());
        }

        if (requestChanges.isEmpty()) {
            throw new NoticeExceptionHandler(ErrorStatus.NOTICE_CHANGES_REQUIRED);
        }
        List<NoticeChange> changes = new ArrayList<>();
        for (int i = 0; i < requestChanges.size(); i++) {
            NoticeRequestDTO.Change change = requestChanges.get(i);
            validateImageUrl(change.getImageUrl());
            validateImageUrl(change.getImageDarkUrl());
            changes.add(NoticeChange.builder()
                    .sortOrder(i)
                    .kind(NoticeChangeKind.valueOf(change.getKind()))
                    .text(change.getText().strip())
                    .note(blankToNull(change.getNote()))
                    .imageUrl(change.getImageUrl())
                    .imageDarkUrl(change.getImageDarkUrl())
                    .build());
        }
        // UPDATE 제목: 비면 첫 변화 text, 보내면 그대로(앞뒤 공백만 제거)
        String title = isBlank(request.getTitle()) ? changes.get(0).getText() : request.getTitle().strip();
        // UPDATE 본문: content 칸이 NOT NULL이라 null·공백만이면 빈 문자열로 저장
        String content = isBlank(request.getContent()) ? "" : request.getContent();
        return new Prepared(type, title, content, appVersion, changes);
    }

    private void validateImageUrl(String url) {
        if (url != null && !fileService.isStoredNoticeImageUrl(url)) {
            throw new NoticeExceptionHandler(ErrorStatus.NOTICE_IMAGE_URL_INVALID);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankToNull(String value) {
        return isBlank(value) ? null : value.strip();
    }

    // ---- 목록 변화 개수 ----

    /** 페이지 안 공지들의 변화 개수를 쿼리 한 번으로 센다(빈 페이지면 쿼리 없음). */
    private Map<Long, Integer> countChanges(List<Notice> notices) {
        if (notices.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = notices.stream().map(Notice::getId).toList();
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : noticeChangeRepository.countByNoticeIds(ids)) {
            counts.put((Long) row[0], ((Number) row[1]).intValue());
        }
        return counts;
    }

    // ---- 수정 때 빠진 그림 파일 정리 ----

    private static Set<String> imageUrls(List<NoticeChange> changes) {
        Set<String> urls = new LinkedHashSet<>();
        for (NoticeChange change : changes) {
            if (change.getImageUrl() != null) {
                urls.add(change.getImageUrl());
            }
            if (change.getImageDarkUrl() != null) {
                urls.add(change.getImageDarkUrl());
            }
        }
        return urls;
    }

    /**
     * 빠진 그림 중 공지 그림 파일(notice_ 접두어)이고 어느 변화 행도 더 쓰지 않는 것만 커밋 뒤에 지운다.
     * 참조 확인은 flush 뒤 이 트랜잭션 안에서 한다(지운 공지의 행도 참조로 본다). 롤백이면 아무것도 지우지 않는다(그림은 따로 올렸으므로).
     * 트랜잭션 동기화가 없으면(단위 테스트 등) 바로 지운다.
     */
    private void deleteUnusedImagesAfterCommit(Long noticeId, Set<String> removedUrls) {
        List<String> targets = new ArrayList<>();
        for (String url : removedUrls) {
            String fileName = url.substring(url.lastIndexOf('/') + 1);
            if (!fileName.startsWith(FileService.NOTICE_IMAGE_FILE_PREFIX)) {
                log.warn("[NoticeService] 공지 그림 파일이 아니어서 지우지 않음 noticeId={}, file={}", noticeId, fileName);
                continue;
            }
            if (noticeChangeRepository.countImageReferences(url) > 0) {
                continue;
            }
            targets.add(url);
        }
        if (targets.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            targets.forEach(url -> deleteImageFile(noticeId, url));
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                targets.forEach(url -> deleteImageFile(noticeId, url));
            }
        });
    }

    // 실패해도 요청은 성공으로 두고 WARN 로그만 남긴다(디스크에 쓰지 않는 파일만 남음)
    private void deleteImageFile(Long noticeId, String url) {
        boolean deleted;
        try {
            deleted = fileService.deleteFile(url);
        } catch (RuntimeException e) {
            deleted = false;
        }
        if (!deleted) {
            log.warn("[NoticeService] 공지 그림 파일 삭제 실패 noticeId={}, file={}", noticeId, url.substring(url.lastIndexOf('/') + 1));
        }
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
