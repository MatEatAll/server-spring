package com.eatall.backend.service.notification;

import com.eatall.backend.domain.enums.NotificationType;
import org.springframework.stereotype.Component;

@Component
public class NotificationMessageFactory {

    public NotificationMessage create(NotificationType type, String actorName, String targetName) {
        return switch (type) {
            case MAP_INVITATION -> new NotificationMessage(
                    actorName + "님으로부터의 초대",
                    targetName + " 지도에 참여해보세요!"
            );
            case MARKER_CREATED -> new NotificationMessage(
                    actorName + "님이 새 마커를 등록했어요",
                    targetName + " 지도에 새 마커가 추가되었어요."
            );
            case REVIEW_CREATED -> new NotificationMessage(
                    actorName + "님이 새 리뷰를 등록했어요",
                    targetName + "에 새로운 리뷰가 등록되었어요."
            );
            case CHAT_MESSAGE_RECEIVED -> new NotificationMessage(
                    actorName + "님의 새 메시지",
                    targetName + " 대화에 새 메시지가 도착했어요."
            );
            case NOTICE_CREATED -> new NotificationMessage(
                    "새 공지가 등록되었어요",
                    targetName + " 공지를 확인해보세요."
            );
            case INQUIRY_ANSWERED -> new NotificationMessage(
                    "문의 답변이 등록되었어요",
                    targetName + " 문의에 대한 답변이 도착했어요."
            );
            case MAP_JOIN_REQUEST -> new NotificationMessage(
                    actorName + "님의 참여 요청",
                    targetName + " 지도에 참여를 요청했어요."
            );
            case MAP_JOIN_ACCEPTED -> new NotificationMessage(
                    actorName + "님이 참여 요청을 수락했어요",
                    targetName + " 지도에 참여했어요."
            );
        };
    }
}
