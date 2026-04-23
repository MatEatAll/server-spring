SET autocommit = 0;

-- 1. 사용자 100명 생성
INSERT INTO users (
    nickname,
    email,
    provider,
    role_name,
    created_at,
    updated_at
)
SELECT
    CONCAT('user', n),
    CONCAT('user', n, '@test.com'),
    'KAKAO',
    'ROLE_USER',
    NOW(),
    NOW()
FROM (
         SELECT @row := @row + 1 AS n
         FROM information_schema.tables, (SELECT @row := 0) r
         LIMIT 100
     ) t;


-- 2. 지도 300개 생성
INSERT INTO map (
    title,
    description,
    default_authority,
    group_category,
    location_category,
    created_at,
    updated_at
)
SELECT
    CONCAT('지도 ', n),
    CONCAT('지도 설명 ', n),
    'ALL',
    'FRIENDS',
    'NEIGHBORHOOD',
    NOW(),
    NOW()
FROM (
         SELECT @row := @row + 1 AS n
         FROM information_schema.tables a,
              (SELECT @row := 0) r
         LIMIT 300
     ) t;


-- 3. map_participation 생성 (지도당 OWNER 1명)
INSERT INTO map_participation (
    map_id,
    user_id,
    authority,
    role,
    created_at,
    updated_at
)
SELECT
    m.id,
    (MOD(m.id - 1, 100) + 1),
    'ALL',
    'OWNER',
    NOW(),
    NOW()
FROM map m;


-- 4. 마커 30,000개 생성 (지도당 약 100개)
INSERT INTO marker (
    map_id,
    user_id,
    marker_name,
    food_category,
    road_address,
    map_x,
    map_y,
    is_deleted,
    created_at,
    updated_at
)
SELECT
    FLOOR((n-1)/100) + 1,
    (MOD(n-1,100)+1),
    CONCAT('맛집 ', n),
    'KOREAN',
    CONCAT('서울 어딘가 ', n),
    37500000 + n,
    127000000 + n,
    0,
    NOW(),
    NOW()
FROM (
         SELECT @row := @row + 1 AS n
         FROM information_schema.tables a,
              information_schema.tables b,
              (SELECT @row := 0) r
         LIMIT 30000
     ) t;


-- 5. 리뷰 200,000개 생성 (마커당 약 6~7개)
INSERT INTO review (
    marker_id,
    user_id,
    content,
    liked,
    disliked,
    created_at,
    updated_at
)
SELECT
    (MOD(n-1,30000)+1),
    (MOD(n-1,100)+1),
    CONCAT('리뷰 내용 ', n),
    RAND() > 0.5,
    RAND() > 0.8,
    NOW(),
    NOW()
FROM (
         SELECT @row := @row + 1 AS n
         FROM information_schema.tables a,
              information_schema.tables b,
              information_schema.tables c,
              (SELECT @row := 0) r
         LIMIT 200000
     ) t;

COMMIT;