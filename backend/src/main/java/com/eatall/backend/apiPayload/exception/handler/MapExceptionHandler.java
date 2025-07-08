package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class MapExceptionHandler extends GeneralException {
    public MapExceptionHandler(BaseErrorCode code){
        super(code);
    }
}
