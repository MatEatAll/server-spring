package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.domain.entity.NoticeChange;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import org.springframework.data.domain.Page;

import java.util.Map;

public class NoticeConverter {

    /** @param changeCount 이 공지의 변화 개수 (목록에서는 묶음 집계 값, 없으면 0) */
    public static NoticeResponseDTO.Summary toSummary(Notice notice, int changeCount) {
        return NoticeResponseDTO.Summary.builder()
                .noticeId(notice.getId())
                .title(notice.getTitle())
                .createdAt(notice.getCreatedAt())
                .type(notice.getTypeOrDefault())
                .changeCount(changeCount)
                .appVersion(notice.getAppVersion())
                .build();
    }

    /** @param changeCounts 공지 id → 변화 개수. 없는 id는 0 */
    public static NoticeResponseDTO.NoticeList toNoticeList(Page<Notice> page, Map<Long, Integer> changeCounts) {
        return NoticeResponseDTO.NoticeList.builder()
                .notices(page.getContent().stream()
                        .map(notice -> toSummary(notice, changeCounts.getOrDefault(notice.getId(), 0)))
                        .toList())
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .hasNext(page.hasNext())
                .build();
    }

    public static NoticeResponseDTO.Detail toDetail(Notice notice) {
        return NoticeResponseDTO.Detail.builder()
                .noticeId(notice.getId())
                .title(notice.getTitle())
                .content(notice.getContent())
                .createdAt(notice.getCreatedAt())
                .updatedAt(notice.getUpdatedAt())
                .type(notice.getTypeOrDefault())
                .appVersion(notice.getAppVersion())
                .changes(notice.getChanges().stream().map(NoticeConverter::toChange).toList())
                .build();
    }

    public static NoticeResponseDTO.Change toChange(NoticeChange change) {
        return NoticeResponseDTO.Change.builder()
                .kind(change.getKind())
                .text(change.getText())
                .note(change.getNote())
                .imageUrl(change.getImageUrl())
                .imageDarkUrl(change.getImageDarkUrl())
                .build();
    }

    public static NoticeResponseDTO.Image toImage(String imageUrl) {
        return NoticeResponseDTO.Image.builder()
                .imageUrl(imageUrl)
                .build();
    }

    public static NoticeResponseDTO.Deleted toDeleted(Notice notice) {
        return NoticeResponseDTO.Deleted.builder()
                .noticeId(notice.getId())
                .build();
    }
}
