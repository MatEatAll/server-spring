package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class WebSocketExceptionHandler extends GeneralException {
    public WebSocketExceptionHandler(BaseErrorCode code) {
        super(code);
    }
}
