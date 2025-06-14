package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.SocialExceptionHandler;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Service
@RequiredArgsConstructor
public class KakaoService {

    private final WebClient webClient = WebClient.builder()
            .baseUrl("https://kapi.kakao.com")
            .build();
    private final ObjectMapper objectMapper;

    @Transactional
    public KakaoUserInfoDTO getUserInfo(String accessToken) {
        log.info("카카오 API 호출 - AccessToken: {}", accessToken);
        try {
            String responseBody = webClient.get()
                    .uri("/v1/oidc/userinfo")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .bodyToMono(String.class)
                    .doOnSuccess(result -> log.info("카카오 API 호출 성공 - 응답: {}", result))
                    .block();

            return objectMapper
                    .readValue(responseBody, KakaoUserInfoDTO.class);

        } catch (JsonProcessingException e){
            log.error("카카오 유저 정보 파싱 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.KAKAO_RESPONSE_PARSE_FAILED);
        } catch (Exception e) {
            log.error("카카오 API 호출 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.KAKAO_API_CALL_FAILED);
        }
    }
}
