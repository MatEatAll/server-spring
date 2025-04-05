package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class UserExceptionHandler extends GeneralException {
    public UserExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
