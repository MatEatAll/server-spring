package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class MarkerExceptionHandler extends GeneralException {
    public MarkerExceptionHandler(BaseErrorCode code) {
        super(code);
    }
}