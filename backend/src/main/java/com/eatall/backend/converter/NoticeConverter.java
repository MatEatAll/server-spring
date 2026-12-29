package com.eatall.backend.converter;

import com.eatall.backend.domain.entity.Notice;
import com.eatall.backend.web.dto.noticedto.NoticeResponseDTO;
import org.springframework.data.domain.Page;

public class NoticeConverter {

    public static NoticeResponseDTO.Summary toSummary(Notice notice) {
        return NoticeResponseDTO.Summary.builder()
                .noticeId(notice.getId())
                .title(notice.getTitle())
                .createdAt(notice.getCreatedAt())
                .build();
    }

    public static NoticeResponseDTO.NoticeList toNoticeList(Page<Notice> page) {
        return NoticeResponseDTO.NoticeList.builder()
                .notices(page.getContent().stream().map(NoticeConverter::toSummary).toList())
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
                .build();
    }

    public static NoticeResponseDTO.Deleted toDeleted(Notice notice) {
        return NoticeResponseDTO.Deleted.builder()
                .noticeId(notice.getId())
                .build();
    }
}
