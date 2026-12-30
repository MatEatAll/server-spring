package com.eatall.backend.domain.enums;

/**
 * 업데이트 공지 변화 항목의 종류 (#214). 새 값은 뒤에만 붙인다. DB 칸은 varchar(10)이다.
 */
public enum NoticeChangeKind {
    NEW,
    BETTER,
    FIXED
}
