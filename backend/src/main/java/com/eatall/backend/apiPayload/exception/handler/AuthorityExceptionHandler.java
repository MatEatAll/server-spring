package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class AuthorityExceptionHandler extends GeneralException {
    public AuthorityExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
