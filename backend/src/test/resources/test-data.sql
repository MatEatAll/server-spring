-- 테스트용 사용자 생성
INSERT INTO users (
    id,
    email,
    nickname,
    role_name,
    created_at,
    updated_at
)
VALUES (
    1,
    'test@test.com',
    'testuser',
    'ROLE_USER',
    NOW(),
    NOW()
);

-- 테스트용 지도 생성
INSERT INTO map (
    id,
    title,
    description,
    default_authority,
    created_at,
    updated_at
)
VALUES (
    1,
    '테스트 지도',
    '마커 생성 테스트용 지도',
    'ALL',
    NOW(),
    NOW()
);

-- 지도 참여 관계 생성 (사용자 1이 지도 1에 참여, 모든 권한)
INSERT INTO map_participation (
    user_id,
    map_id,
    authority,
    role,
    created_at,
    updated_at
)
VALUES (
    1,
    1,
    'ALL',
    'OWNER',
    NOW(),
    NOW()
);