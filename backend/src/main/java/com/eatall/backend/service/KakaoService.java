package com.eatall.backend.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

@Slf4j
@Service
public class KakaoService {

    private final WebClient webClient = WebClient.builder()
            .baseUrl("https://kapi.kakao.com")
            .build();

    public String getUserInfo(String accessToken) {
        log.info("카카오 API 호출 - AccessToken: {}", accessToken);
        try {
            return webClient.get()
                    .uri("/v1/oidc/userinfo")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .bodyToMono(String.class)
                    .doOnSuccess(result -> log.info("카카오 API 호출 성공 - 응답: {}", result))
                    .block();
        } catch (Exception e) {
            log.error("카카오 API 호출 에러", e);
            throw e;
        }
    }
}
