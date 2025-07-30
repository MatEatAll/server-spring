package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

public class FileExceptionHandler extends GeneralException {
    public FileExceptionHandler(BaseErrorCode code){
        super(code);
    }
}