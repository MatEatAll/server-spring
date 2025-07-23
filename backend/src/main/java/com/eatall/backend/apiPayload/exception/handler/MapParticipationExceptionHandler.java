package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class MapParticipationExceptionHandler extends GeneralException {
    public MapParticipationExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
