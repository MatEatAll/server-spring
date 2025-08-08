package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class AdminExceptionHandler extends GeneralException {
    public AdminExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
