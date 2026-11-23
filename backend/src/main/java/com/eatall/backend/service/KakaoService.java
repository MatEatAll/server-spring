package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.SocialExceptionHandler;
import com.eatall.backend.web.dto.socialdto.response.KakaoUserInfoDTO;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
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
        log.info("카카오 API 호출");
        try {
            String responseBody = webClient.get()
                    .uri("/v2/user/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                    .retrieve()
                    .bodyToMono(String.class)
                    // 응답에 이메일, 프로필 등 개인정보가 있어 본문은 로그에 남기지 않음
                    .doOnSuccess(result -> log.info("카카오 사용자 정보 조회 성공"))
                    .block();

            return parseUserInfo(responseBody);

        } catch (JsonProcessingException e){
            log.error("카카오 유저 정보 파싱 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.KAKAO_RESPONSE_PARSE_FAILED);
        } catch (Exception e) {
            log.error("카카오 API 호출 에러", e);
            throw new SocialExceptionHandler(ErrorStatus.KAKAO_API_CALL_FAILED);
        }
    }

    KakaoUserInfoDTO parseUserInfo(String responseBody) throws JsonProcessingException {
        JsonNode root = objectMapper.readTree(responseBody);
        JsonNode kakaoAccount = root.path("kakao_account");
        JsonNode profile = kakaoAccount.path("profile");

        boolean isDefaultImage = profile.path("is_default_image").asBoolean(false);

        return KakaoUserInfoDTO.builder()
                .email(getNullableText(kakaoAccount, "email"))
                .profileImageUrl(getNullableText(profile, "profile_image_url"))
                .defaultProfileImage(isDefaultImage)
                .build();
    }

    private String getNullableText(JsonNode node, String fieldName) {
        JsonNode field = node.path(fieldName);
        return field.isMissingNode() || field.isNull() ? null : field.asText();
    }
}
