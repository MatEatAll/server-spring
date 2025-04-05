package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class SocialExceptionHandler extends GeneralException {

    public SocialExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
