package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class TokenExceptionHandler extends GeneralException {
    public TokenExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
