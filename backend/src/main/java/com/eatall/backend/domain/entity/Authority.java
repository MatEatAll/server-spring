package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.RoleType;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Getter
@Builder
@AllArgsConstructor
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Authority{

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "role_name", length = 50, nullable = false, unique = true)
    @Enumerated(EnumType.STRING)
    private RoleType roleName;
}