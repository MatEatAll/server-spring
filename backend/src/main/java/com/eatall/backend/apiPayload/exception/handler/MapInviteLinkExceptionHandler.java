package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;
import lombok.Getter;

/**
 * 지도 초대 링크 예외 (#201). 실패 응답에 result를 함께 실을 수 있다(링크 참여 때 이미 멤버면 mapId).
 */
@Getter
public class MapInviteLinkExceptionHandler extends GeneralException {
    private final transient Object result;

    public MapInviteLinkExceptionHandler(BaseErrorCode code) {
        this(code, null);
    }

    public MapInviteLinkExceptionHandler(BaseErrorCode code, Object result) {
        super(code);
        this.result = result;
    }
}
