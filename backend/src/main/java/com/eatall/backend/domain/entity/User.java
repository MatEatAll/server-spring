package com.eatall.backend.domain.entity;

import com.eatall.backend.domain.common.BaseEntity;
import com.eatall.backend.domain.enums.ImageType;
import com.eatall.backend.domain.enums.RoleType;
import com.eatall.backend.domain.enums.SocialType;
import com.eatall.backend.domain.mapping.MapInvitation;
import com.eatall.backend.domain.mapping.MapParticipation;
import jakarta.persistence.*;
import lombok.*;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "users")
@Getter
@Builder
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor
public class User extends BaseEntity {

    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nickname", nullable = false, length = 100, unique = true)
    private String nickname;

    @Column(name = "email", nullable = false, length = 100, unique = true)
    private String email;

    @Column(name = "custom_image_type")
    @Enumerated(EnumType.STRING)
    private ImageType customImageType;

    @Column(name = "profile_image", length = 255)
    private String profileImage;

    @Column(name = "provider")
    @Enumerated(EnumType.STRING)
    private SocialType provider;

    @Column(name = "fcm_token", length = 512, unique = true)
    private String fcmToken;

    @Column(name = "is_notification_enabled", nullable = false)
    @Builder.Default
    private Boolean isNotificationEnabled = false;

    @Column(name = "role_name", length = 50, nullable = false)
    @Enumerated(EnumType.STRING)
    private RoleType roleName;

    @Column(name = "password")
    private String password;

    public void updateFcmToken(String fcmToken) {
        this.fcmToken = fcmToken;
    }

    public void clearFcmToken() {
        this.fcmToken = null;
    }

    public void updateNotificationSetting(Boolean enabled) {
        this.isNotificationEnabled = enabled;
    }

    public void updateProfileImage(String profileImage, ImageType customImageType) {
        this.profileImage = profileImage;
        this.customImageType = customImageType;
    }

    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<MapParticipation> participations = new ArrayList<>();

    @OneToMany(mappedBy = "sender", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<MapInvitation> sentInvitations = new ArrayList<>();

    @OneToMany(mappedBy = "receiver", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<MapInvitation> receivedInvitations = new ArrayList<>();

    @OneToMany(mappedBy = "receiver", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<Notification> notifications = new ArrayList<>();

    // 약관 동의 기록(#204). 탈퇴(users 삭제) 때 함께 지운다. 저장은 UserTermsAgreementRepository로 한다.
    @OneToMany(mappedBy = "user", cascade = CascadeType.REMOVE, orphanRemoval = true)
    @Builder.Default
    private List<UserTermsAgreement> termsAgreements = new ArrayList<>();
}
