package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class ChatExceptionHandler extends GeneralException {
    public ChatExceptionHandler(BaseErrorCode code) {
        super(code);
    }
}
