package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.TermsType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * 사용자가 동의한 약관 판 (#204). 약관 글은 서버에 두지 않고 판 문자열과 서버 시각만 남긴다.
 * (사용자, 종류, 판)은 한 행뿐이고 판이 바뀌면 새 행을 더해 이력을 남긴다.
 * 탈퇴 때는 User.termsAgreements cascade로 함께 지워진다.
 */
@Entity
@Table(name = "user_terms_agreement",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_user_terms_agreement_user_type_version",
                columnNames = {"user_id", "terms_type", "version"}))
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class UserTermsAgreement extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // MySQL enum 칸이면 종류를 더할 때 운영 DB가 새 값을 거절한다(#133). 이름을 글자 칸에 저장한다.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "terms_type", length = 30, nullable = false)
    private TermsType termsType;

    @Column(name = "version", length = 50, nullable = false)
    private String version;

    // 처음 동의한 서버 시각. 같은 판을 다시 보내도 바꾸지 않는다.
    @Column(name = "agreed_at", nullable = false)
    private LocalDateTime agreedAt;
}
