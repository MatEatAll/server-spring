package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Notice;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface NoticeRepository extends JpaRepository<Notice, Long> {

    // 지운 공지는 빼고 읽는다. 정렬은 호출하는 쪽 PageRequest에서 정한다.
    Page<Notice> findAllByDeletedAtIsNull(Pageable pageable);

    Optional<Notice> findByIdAndDeletedAtIsNull(Long id);
}
