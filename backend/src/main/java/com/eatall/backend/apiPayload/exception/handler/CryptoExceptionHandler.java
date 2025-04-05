package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class CryptoExceptionHandler extends GeneralException {
    public CryptoExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
