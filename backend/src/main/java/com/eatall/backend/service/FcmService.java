package com.eatall.backend.service;

import com.eatall.backend.domain.entity.Notification;
import com.eatall.backend.domain.entity.User;
import com.eatall.backend.domain.enums.NotificationType;
import com.eatall.backend.domain.mapping.MapParticipation;
import com.eatall.backend.repository.MapParticipationRepository;
import com.eatall.backend.repository.NotificationRepository;
import com.eatall.backend.repository.UserRepository;
import com.eatall.backend.service.notification.NotificationMessage;
import com.eatall.backend.service.notification.NotificationMessageFactory;
import com.google.firebase.FirebaseApp;
import com.google.firebase.messaging.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.List;


@Slf4j
@Service
@RequiredArgsConstructor
public class FcmService {
    private final UserService userService;
    private final UserRepository userRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationMessageFactory notificationMessageFactory;

    public String sendMessage(String userFcmToken, Notification notification) throws FirebaseMessagingException {
        Message message = Message.builder()
                .setToken(userFcmToken)
                .putData("title", notification.getTitle())
                .putData("body", notification.getBody())
                .putData("notificationId", notification.getId().toString())
                .putData("eventType", notification.getType().name())
                .putData("eventId", notification.getEventId() == null ? "" : notification.getEventId().toString())
                .build();

        return FirebaseMessaging.getInstance().send(message);
    }

    @Async
    public void sendToUser(NotificationType type, User receiver, String actorName, String targetName, Long eventId) {
        sendToUserInternal(receiver, type, actorName, targetName, eventId);
    }

    @Async
    public void sendToMapMembers(NotificationType type, Long mapId, Long actorUserId, String actorName, String targetName, Long eventId) {
        List<MapParticipation> participations = mapParticipationRepository.findAllByMapId(mapId);

        participations.stream()
                .map(MapParticipation::getUser)
                .filter(user -> !user.getId().equals(actorUserId))
                .forEach(user -> sendToUserInternal(user, type, actorName, targetName, eventId));
    }

    /*
    * 공지사항 등록 기능에서 추후 사용 예정
    * */
    @Async
    public void sendToAllUsers(NotificationType type, String actorName, String targetName, Long eventId) {
        List<User> users = userRepository.findAllByIsNotificationEnabledTrueAndFcmTokenIsNotNull();

        users.forEach(user -> sendToUserInternal(user, type, actorName, targetName, eventId));
    }

    private void sendToUserInternal(User receiver, NotificationType type, String actorName, String targetName, Long eventId) {
        Long receiverId = receiver.getId();
        NotificationMessage notificationMessage = notificationMessageFactory.create(type, actorName, targetName);
        Notification savedNotification = notificationRepository.save(Notification.builder()
                .receiver(receiver)
                .type(type)
                .title(notificationMessage.title())
                .body(notificationMessage.body())
                .eventId(eventId)
                .build());

        if (FirebaseApp.getApps().isEmpty()) {
            log.warn("FirebaseApp is not initialized. Skipping FCM delivery. receiverId={}, type={}", receiverId, type);
            return;
        }

        if (receiver.getIsNotificationEnabled() == null || !receiver.getIsNotificationEnabled()) {
            log.info("유저가 알림 수신을 거부한 상태입니다. receiverId={}", receiverId);
            return;
        }

        String fcmToken = receiver.getFcmToken();
        if (fcmToken == null || fcmToken.isBlank()) {
            log.info("FCM 토큰이 존재하지 않아 알림을 전송할 수 없습니다. receiverId={}", receiverId);
            return;
        }

        try {
            sendMessage(fcmToken, savedNotification);
            log.info("FCM 알림 전송 완료 → receiverId={}, type={}, notificationId={}", receiverId, type, savedNotification.getId());
        } catch (FirebaseMessagingException e) {
            handleFailedDelivery(receiverId, e);
        } catch (Exception e) {
            log.error("FCM 알림 전송 중 예외 발생 → receiverId={}, type={}, error={}", receiverId, type, e.getMessage());
        }
    }

    private void handleFailedDelivery(Long receiverId, FirebaseMessagingException e) {
        MessagingErrorCode errorCode = e.getMessagingErrorCode();
        if (errorCode == MessagingErrorCode.UNREGISTERED || errorCode == MessagingErrorCode.INVALID_ARGUMENT) {
            log.warn("만료되거나 유효하지 않은 FCM 토큰 발견. DB에서 삭제 처리 합니다. receiverId={}, errorCode={}", receiverId, errorCode);
            userService.clearFcmToken(receiverId);
        }
        log.error("FCM 알림 전송 실패 → receiverId={}, error={}", receiverId, e.getMessage());
    }
}
