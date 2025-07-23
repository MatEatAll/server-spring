package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.FcmExceptionHandler;
import com.eatall.backend.apiPayload.exception.handler.TokenExceptionHandler;
import com.eatall.backend.domain.entity.Map;
import com.eatall.backend.domain.entity.User;
import com.google.firebase.messaging.FirebaseMessaging;
import com.google.firebase.messaging.FirebaseMessagingException;
import com.google.firebase.messaging.Message;
import com.google.firebase.messaging.Notification;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;


@Slf4j
@Service
public class FcmService {
    public String sendMessage(String userFcmToken, String title, String body) throws FirebaseMessagingException {
        Notification notification = Notification.builder()
                .setTitle(title)
                .setBody(body)
                .build();

        Message message = Message.builder()
                .setToken(userFcmToken)
                .setNotification(notification)
                .build();

        return FirebaseMessaging.getInstance().send(message);
    }

    @Async
    public void sendInvitation(User receiver, User sender, Map map){
        Long receiverId = receiver.getId();
        String fcmToken = receiver.getFcm_token();

        if (fcmToken == null || fcmToken.isBlank()) {
            throw new TokenExceptionHandler(ErrorStatus.FCM_TOKEN_NOT_EXISTS);
        }

        try {
            String title = sender.getNickname() + "님으로부터의 초대";
            String body = map.getTitle() + "지도에 참여해보세요!";

            sendMessage(fcmToken, title, body);
            log.info("FCM 초대 알림 전송 완료 → receiverId={}, mapId={}", receiverId, map.getId());
        } catch (FirebaseMessagingException e) {
            log.error("FCM 알림 전송 실패 → receiverId={}, error={}", receiverId, e.getMessage());
            throw new FcmExceptionHandler(ErrorStatus.FCM_SEND_FAILED);
        }

    }
}