package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class RedisExceptionHandler extends GeneralException {
    public RedisExceptionHandler(BaseErrorCode code) {
        super(code);
    }
}
