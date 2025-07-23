package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class FcmExceptionHandler extends GeneralException {
    public FcmExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
