package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    boolean existsByNickname(String nickname);

    Optional<User> findByNickname(String nickname);
    Optional<User> findById(Long userId);
}
