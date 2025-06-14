package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.User;
import org.springframework.data.jpa.repository.EntityGraph;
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

    // 검색어 포함한 문자열 검색
    @Query("SELECT u FROM User u WHERE u.nickname LIKE %:keyword%")
    List<User> searchByNickname(@Param("keyword") String keyword);

//    @EntityGraph(attributePaths = "authorities")
//    Optional<User> findOneWithAuthoritiesByUsername(String nickname);
}
