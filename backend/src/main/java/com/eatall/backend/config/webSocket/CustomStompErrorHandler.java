package com.eatall.backend.config.webSocket;

import org.springframework.messaging.Message;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

import java.nio.charset.StandardCharsets;

@Component
public class CustomStompErrorHandler extends StompSubProtocolErrorHandler {

  @Override
  public Message<byte[]> handleClientMessageProcessingError(
          Message<byte[]> clientMessage,
          Throwable ex) {

    String errorMessage = ex.getMessage();

    StompHeaderAccessor accessor = StompHeaderAccessor.create(StompCommand.ERROR);
    accessor.setLeaveMutable(true);

    return MessageBuilder.createMessage(
            errorMessage.getBytes(StandardCharsets.UTF_8),
            accessor.getMessageHeaders()
    );
  }
}