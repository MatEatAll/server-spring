package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Authority;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.RoleType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AuthorityRepository extends JpaRepository<Authority, Long> {
    Optional<Authority> findByRoleName(RoleType roleName);
}