package com.eatall.backend.apiPayload.code.status;

import com.eatall.backend.apiPayload.code.BaseCode;
import com.eatall.backend.apiPayload.code.ReasonDTO;
import lombok.AllArgsConstructor;
import lombok.Getter;
import org.springframework.http.HttpStatus;

@Getter
@AllArgsConstructor
public enum SuccessStatus implements BaseCode {
    //일반적인 성공 응답
    _OK(HttpStatus.OK, "OK200", "성공"),

    //토큰
    REFRESH_TOKEN_NOT_EXPIRED(HttpStatus.OK,"TOKEN200_1","Refresh Token이 아직 유효합니다."),

    //유저
    NICKNAME_NOT_EXISTS(HttpStatus.OK, "USER200_1", "존재하지 않는 유저 닉네임입니다.")
    ;

    private final HttpStatus httpStatus;
    private final String code;
    private final String message;

    @Override
    public ReasonDTO getReason() {
        return ReasonDTO.builder()
                .message(message)
                .code(code)
                .isSuccess(true)
                .build();
    }

    @Override
    public ReasonDTO getReasonHttpStatus() {
        return ReasonDTO.builder()
                .message(message)
                .code(code)
                .isSuccess(true)
                .httpStatus(httpStatus)
                .build()
                ;
    }
}
