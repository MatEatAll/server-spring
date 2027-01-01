package com.eatall.backend.domain.enums;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;

import java.util.Locale;

/**
 * 회원 탈퇴 때 내가 쓴 리뷰·등록한 마커를 어떻게 할지 (#227, #212 설계 §4-1·§4-2).
 * 요청 쿼리 값으로만 받고 DB에 저장하지 않는다.
 */
public enum WithdrawContents {
    /** 작성자 없이 남긴다(기본값, 1단계 동작) */
    KEEP,
    /** 내 리뷰를 지우고, 다른 사람 리뷰가 없는 내 마커를 지운다 */
    DELETE;

    /**
     * 쿼리 값 해석: 대소문자 무관, 앞뒤 공백 무시. 없음(null)·빈 값·공백뿐이면 KEEP(예전 앱 호환).
     * KEEP·DELETE 밖의 값은 되돌릴 수 없는 삭제를 조용히 바꾸지 않도록 USER400-6.
     */
    public static WithdrawContents parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return KEEP;
        }
        String value = raw.strip().toUpperCase(Locale.ROOT);
        for (WithdrawContents contents : values()) {
            if (contents.name().equals(value)) {
                return contents;
            }
        }
        throw new UserExceptionHandler(ErrorStatus.INVALID_WITHDRAW_CONTENTS);
    }
}
