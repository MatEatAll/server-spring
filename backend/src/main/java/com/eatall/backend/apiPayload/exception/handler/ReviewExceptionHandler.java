package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class ReviewExceptionHandler extends GeneralException {

    public ReviewExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
