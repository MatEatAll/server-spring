package com.eatall.backend.service;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.apiPayload.exception.handler.UserExceptionHandler;
import com.eatall.backend.web.dto.socialdto.response.NaverLoginResponseDTO;
import com.eatall.backend.web.dto.socialdto.response.NaverUserInfoDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class NaverLoginService {
    private final RestTemplate restTemplate = new RestTemplate();

    private static final String USER_INFO_URL = "https://openapi.naver.com/v1/nid/me";

    public NaverUserInfoDTO getUserInfo(String accessToken) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);

            HttpEntity<String> request = new HttpEntity<>(headers);

            ResponseEntity<NaverLoginResponseDTO> response = restTemplate.exchange(
                    USER_INFO_URL,
                    HttpMethod.GET,
                    request,
                    NaverLoginResponseDTO.class
            );

            log.info("네이버 사용자 정보 조회 성공");
            return NaverUserInfoDTO.fromNaverResponse(response.getBody());
        } catch (Exception e) {
            log.error("네이버 사용자 정보 조회 실패", e);
            throw new UserExceptionHandler(ErrorStatus.NAVER_USER_INFO_FAILED);
        }
    }
}
