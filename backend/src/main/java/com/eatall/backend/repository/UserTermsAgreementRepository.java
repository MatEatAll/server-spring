package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.UserTermsAgreement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface UserTermsAgreementRepository extends JpaRepository<UserTermsAgreement, Long> {

    // 한 사용자의 동의 이력 전부(종류 3개 × 판 수라 작다). 종류별 최신 고르기는 서비스에서 한다 (#204)
    List<UserTermsAgreement> findAllByUserId(Long userId);
}
