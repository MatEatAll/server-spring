package com.eatall.backend.domain.constant;

public final class UserConstant {

    public static final String WITHDRAWN_USER_NICKNAME = "존재하지 않는 회원입니다";

    /** 내가 차단한 사람의 이름을 가릴 때 쓰는 닉네임 (#204). 프로필 사진은 null로 준다 */
    public static final String BLOCKED_USER_NICKNAME = "차단한 사용자";

    private UserConstant() {
    }
}
