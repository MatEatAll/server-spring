package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Map;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MapRepository extends JpaRepository<Map, Long> {
    boolean existsById(Long id);
}
