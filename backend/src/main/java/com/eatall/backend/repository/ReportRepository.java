package com.eatall.backend.repository;

import com.eatall.backend.domain.entity.Report;
import com.eatall.backend.domain.enums.ReportStatus;
import com.eatall.backend.domain.enums.ReportTargetType;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 신고 (#204). 관리자 목록에 필요한 대상 존재 확인도 여기 둔다(기존 저장소·서비스 생성자를 바꾸지 않게).
 */
public interface ReportRepository extends JpaRepository<Report, Long> {

    Optional<Report> findByReporterIdAndTargetTypeAndTargetId(Long reporterId, ReportTargetType targetType, Long targetId);

    /** 관리자 처리: 같은 신고를 두 관리자가 동시에 처리하지 않게 행을 잠근다 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM Report r WHERE r.id = :id")
    Optional<Report> findByIdForUpdate(@Param("id") Long id);

    /** 관리자 목록. 필터가 null이면 그 조건 없음. 신고자는 탈퇴로 비어 있을 수 있어 LEFT JOIN. 정렬은 Pageable로 */
    @Query(value = "SELECT r FROM Report r LEFT JOIN FETCH r.reporter "
            + "WHERE (:status IS NULL OR r.status = :status) AND (:targetType IS NULL OR r.targetType = :targetType)",
            countQuery = "SELECT COUNT(r) FROM Report r "
                    + "WHERE (:status IS NULL OR r.status = :status) AND (:targetType IS NULL OR r.targetType = :targetType)")
    Page<Report> search(@Param("status") ReportStatus status, @Param("targetType") ReportTargetType targetType, Pageable pageable);

    /** 대상별 신고 수(상태 하나). 결과 행: [targetType, targetId, count]. 번호가 같은 다른 종류도 섞여 나오므로 쓰는 쪽에서 (종류, 번호)로 맞춘다 */
    @Query("SELECT r.targetType, r.targetId, COUNT(r) FROM Report r "
            + "WHERE r.status = :status AND r.targetId IN :targetIds GROUP BY r.targetType, r.targetId")
    List<Object[]> countByStatusGroupByTarget(@Param("status") ReportStatus status, @Param("targetIds") Collection<Long> targetIds);

    List<Report> findAllByTargetTypeAndTargetIdAndStatus(ReportTargetType targetType, Long targetId, ReportStatus status);

    // ---- 대상이 지금도 있는지 (관리자 목록 targetExists, 종류별 한 번씩) ----

    @Query("SELECT r.id FROM Review r WHERE r.id IN :ids")
    List<Long> findExistingReviewIds(@Param("ids") Collection<Long> ids);

    /** 지운(soft delete) 마커도 행이 있으면 있음으로 본다(관리자 REMOVE로 하드 삭제할 수 있음) */
    @Query("SELECT m.id FROM Marker m WHERE m.id IN :ids")
    List<Long> findExistingMarkerIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT m.id FROM Map m WHERE m.id IN :ids")
    List<Long> findExistingMapIds(@Param("ids") Collection<Long> ids);

    @Query("SELECT u.id FROM User u WHERE u.id IN :ids")
    List<Long> findExistingUserIds(@Param("ids") Collection<Long> ids);

    /**
     * 회원 탈퇴 전 정리: 그 회원이 한 신고는 지우지 않고 신고자만 비운다(운영 기록 보존).
     * 신고당한 기록(target_user_id)은 그대로 둔다.
     */
    @Modifying
    @Query("UPDATE Report r SET r.reporter = null WHERE r.reporter.id = :userId")
    int clearReporterByUserId(@Param("userId") Long userId);
}
