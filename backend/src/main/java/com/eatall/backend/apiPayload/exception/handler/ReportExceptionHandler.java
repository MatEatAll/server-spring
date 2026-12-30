package com.eatall.backend.apiPayload.exception.handler;

import com.eatall.backend.apiPayload.code.BaseErrorCode;
import com.eatall.backend.apiPayload.exception.GeneralException;

/** 신고 (#204) 오류 */
public class ReportExceptionHandler extends GeneralException {
    public ReportExceptionHandler(BaseErrorCode code) {
        super(code);
    }
}
