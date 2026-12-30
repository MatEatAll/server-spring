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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;


@Slf4j
@Service
@RequiredArgsConstructor
public class FcmService {
    private final UserService userService;
    private final UserRepository userRepository;
    private final MapParticipationRepository mapParticipationRepository;
    private final NotificationRepository notificationRepository;
    private final NotificationMessageFactory notificationMessageFactory;

    /** FCM data의 기존 키. 추가 data가 이 키를 덮어쓰지 못한다 (#177) */
    static final Set<String> BASE_DATA_KEYS = Set.of("title", "body", "notificationId", "eventType", "eventId");

    public String sendMessage(String userFcmToken, Notification notification) throws FirebaseMessagingException {
        return sendMessage(userFcmToken, notification, Map.of());
    }

    public String sendMessage(String userFcmToken, Notification notification, Map<String, String> extraData) throws FirebaseMessagingException {
        return FirebaseMessaging.getInstance().send(buildMessage(userFcmToken, notification, extraData));
    }

    /**
     * 전송 메시지를 만든다.
     * - Android 전달 우선순위 HIGH (#177)
     * - 추가 data를 먼저 넣고 기존 5개 키를 나중에 넣어, 기존 키 이름·값 형식이 바뀌지 않게 한다. 추가 data의 null 값은 "".
     */
    Message buildMessage(String userFcmToken, Notification notification, Map<String, String> extraData) {
        Message.Builder builder = Message.builder()
                .setToken(userFcmToken)
                .setAndroidConfig(AndroidConfig.builder()
                        .setPriority(AndroidConfig.Priority.HIGH)
                        .build());

        if (extraData != null) {
            extraData.forEach((key, value) -> {
                if (key != null && !BASE_DATA_KEYS.contains(key)) {
                    builder.putData(key, value == null ? "" : value);
                }
            });
        }

        return builder
                .putData("title", notification.getTitle())
                .putData("body", notification.getBody())
                .putData("notificationId", notification.getId().toString())
                .putData("eventType", notification.getType().name())
                .putData("eventId", notification.getEventId() == null ? "" : notification.getEventId().toString())
                .build();
    }

    /**
     * 추가 data를 만든다. 인자는 키(문자열), 값 순서의 짝이다 (#177).
     * 값은 문자열로 바꾸고(Long id → "12"), null 값은 ""로 바꾼다(기존 eventId와 같은 규칙).
     * 예: FcmService.extraData("mapId", 12L, "markerId", 34L)
     */
    public static Map<String, String> extraData(Object... keyValues) {
        if (keyValues.length % 2 != 0) {
            throw new IllegalArgumentException("extraData는 키와 값을 짝으로 받아야 합니다.");
        }
        Map<String, String> data = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            Object value = keyValues[i + 1];
            data.put(String.valueOf(keyValues[i]), value == null ? "" : value.toString());
        }
        return data;
    }

    @Async
    public void sendToUser(NotificationType type, User receiver, String actorName, String targetName, Long eventId) {
        sendToUserInternal(receiver, type, actorName, targetName, eventId, Map.of());
    }

    @Async
    public void sendToUser(NotificationType type, User receiver, String actorName, String targetName, Long eventId,
                           Map<String, String> extraData) {
        sendToUserInternal(receiver, type, actorName, targetName, eventId, extraData);
    }

    @Async
    public void sendToMapMembers(NotificationType type, Long mapId, Long actorUserId, String actorName, String targetName, Long eventId) {
        sendToMapMembersInternal(type, mapId, actorUserId, actorName, targetName, eventId, Map.of());
    }

    @Async
    public void sendToMapMembers(NotificationType type, Long mapId, Long actorUserId, String actorName, String targetName, Long eventId,
                                 Map<String, String> extraData) {
        sendToMapMembersInternal(type, mapId, actorUserId, actorName, targetName, eventId, extraData);
    }

    /**
     * @Async 스레드에는 영속성 컨텍스트가 없으므로 수신자(User)를 JOIN FETCH로 함께 읽는다 (#177).
     * 한 수신자에서 예외가 나도 나머지 수신자 전송은 계속한다.
     */
    private void sendToMapMembersInternal(NotificationType type, Long mapId, Long actorUserId, String actorName, String targetName,
                                          Long eventId, Map<String, String> extraData) {
        List<MapParticipation> participations = mapParticipationRepository.findAllWithUserByMapId(mapId);

        // 행위자(마커·리뷰 작성자)를 차단한 멤버에게는 보내지 않는다 (#204 R5). 알림 종류·데이터 키는 그대로
        Set<Long> blockerIds = actorUserId == null
                ? Set.of()
                : new HashSet<>(mapParticipationRepository.findUserIdsBlockingInMap(mapId, actorUserId));

        participations.stream()
                .map(MapParticipation::getUser)
                .filter(user -> !user.getId().equals(actorUserId))
                .filter(user -> !blockerIds.contains(user.getId()))
                .forEach(user -> {
                    try {
                        sendToUserInternal(user, type, actorName, targetName, eventId, extraData);
                    } catch (Exception e) {
                        log.error("FCM 지도 멤버 알림 처리 중 예외 발생 → mapId={}, receiverId={}, type={}, error={}",
                                mapId, user.getId(), type, e.toString());
                    }
                });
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
        sendToUserInternal(receiver, type, actorName, targetName, eventId, Map.of());
    }

    private void sendToUserInternal(User receiver, NotificationType type, String actorName, String targetName, Long eventId,
                                    Map<String, String> extraData) {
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
            sendMessage(fcmToken, savedNotification, extraData);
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
