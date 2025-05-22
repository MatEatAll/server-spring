package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Authority;
import com.eatall.backend.domain.mapping.UserAuthority;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface UserAuthorityRepository extends JpaRepository<UserAuthority, Long> {
    @Query("SELECT ua.authority FROM UserAuthority ua WHERE ua.user.id = :userId")
    List<UserAuthority> findAuthoritiesByUserId(@Param("userId") Long userId);
}
