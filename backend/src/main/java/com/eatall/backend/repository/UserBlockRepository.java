package com.eatall.backend.repository;

import com.eatall.backend.domain.mapping.UserBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * 사용자 차단 기록 (#204). 차단·풀기·목록·탈퇴 정리에 쓴다.
 * 다른 기능(리뷰·마커·지도·알림)의 '차단했는지' 조회는 UserRepository·MapParticipationRepository에 있다
 * (그 서비스들의 기존 단위 테스트가 생성자에 새 저장소가 없어도 그대로 돌도록).
 */
public interface UserBlockRepository extends JpaRepository<UserBlock, Long> {

    Optional<UserBlock> findByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    boolean existsByBlockerIdAndBlockedId(Long blockerId, Long blockedId);

    // 내가 차단한 목록: 차단당한 사람을 함께 읽고(항목마다 추가 조회 없음) 차단 시각 최신순
    @Query("""
            SELECT b FROM UserBlock b
            JOIN FETCH b.blocked
            WHERE b.blocker.id = :blockerId
            ORDER BY b.createdAt DESC, b.id DESC
            """)
    List<UserBlock> findAllWithBlockedByBlockerId(@Param("blockerId") Long blockerId);

    // 차단 풀기. 지운 행 수(0 또는 1)
    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.blocker.id = :blockerId AND b.blocked.id = :blockedId")
    int deleteByBlockerIdAndBlockedId(@Param("blockerId") Long blockerId, @Param("blockedId") Long blockedId);

    // 회원 탈퇴 정리: 그 회원이 차단한 행과 차단당한 행 모두. 지운 행 수
    @Modifying
    @Query("DELETE FROM UserBlock b WHERE b.blocker.id = :userId OR b.blocked.id = :userId")
    int deleteAllInvolvingUser(@Param("userId") Long userId);
}
