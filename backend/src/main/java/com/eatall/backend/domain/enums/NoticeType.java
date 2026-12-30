package com.eatall.backend.domain.enums;

/**
 * 공지 종류 (#214). 이 기능 전에 올린 공지(type 칸 null)는 NOTICE로 읽는다.
 * 새 값은 뒤에만 붙인다. DB 칸은 varchar(10)이다.
 */
public enum NoticeType {
    UPDATE,
    NOTICE
}
