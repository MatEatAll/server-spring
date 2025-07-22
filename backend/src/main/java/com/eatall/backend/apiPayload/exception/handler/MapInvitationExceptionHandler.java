package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class MapInvitationExceptionHandler extends GeneralException {
    public MapInvitationExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
