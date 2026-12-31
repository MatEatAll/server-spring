package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByNickname(String nickname);
    boolean existsByEmail(String email);

    Optional<User> findByEmail(String email);
    Optional<User> findByNickname(String nickname);
    Optional<User> findById(Long userId);
    Optional<User> findByFcmToken(String fcmToken);
    List<User> findAllByIsNotificationEnabledTrueAndFcmTokenIsNotNull();

    // 검색어 포함한 문자열 검색
    @Query("SELECT u FROM User u WHERE u.nickname LIKE %:keyword%")
    List<User> searchByNickname(@Param("keyword") String keyword);

    /**
     * 지도 소유자 찾기 (#221). 닉네임에 검색어가 들어 있고 찾기를 켠 지도를 ownerRole(OWNER)로 가진 사람.
     * 순서: 같은 닉네임(exact) → 검색어로 시작(prefix) → 나머지, 같은 단계 안은 닉네임 → id. 개수는 pageable로 자른다.
     * contains·prefix는 '!'로 이스케이프한 LIKE 패턴(%, _, ! 를 보통 글자로), exact는 이스케이프하지 않은 검색어. 로그인했으면 viewerId 제외.
     */
    @Query("""
        SELECT u FROM User u
        WHERE u.nickname LIKE :contains ESCAPE '!'
          AND (:viewerId IS NULL OR u.id <> :viewerId)
          AND EXISTS (
              SELECT mp.id FROM MapParticipation mp JOIN mp.map m
              WHERE mp.user = u AND mp.role = :ownerRole AND m.discoverable = true
          )
        ORDER BY CASE WHEN u.nickname = :exact THEN 0
                      WHEN u.nickname LIKE :prefix ESCAPE '!' THEN 1
                      ELSE 2 END,
                 u.nickname ASC, u.id ASC
    """)
    List<User> searchDiscoverableOwners(@Param("contains") String contains,
                                        @Param("prefix") String prefix,
                                        @Param("exact") String exact,
                                        @Param("viewerId") Long viewerId,
                                        @Param("ownerRole") com.eatall.backend.domain.enums.MapRole ownerRole,
                                        org.springframework.data.domain.Pageable pageable);

    // ===== 사용자 차단 (#204) 조회. 차단·풀기·목록은 UserBlockRepository =====

    /** blockerId가 차단한 사람들의 id (리뷰 숨김·이름 가림용, 차단이 없으면 빈 목록) */
    @Query("SELECT b.blocked.id FROM UserBlock b WHERE b.blocker.id = :blockerId")
    List<Long> findBlockedUserIdsByBlockerId(@Param("blockerId") Long blockerId);

    /** blockerId가 blockedId를 차단했는지 (초대·참여 요청·수락·링크 참여 막기, 리뷰 상세 숨김) */
    @Query("SELECT COUNT(b) > 0 FROM UserBlock b WHERE b.blocker.id = :blockerId AND b.blocked.id = :blockedId")
    boolean isBlocking(@Param("blockerId") Long blockerId, @Param("blockedId") Long blockedId);
}
