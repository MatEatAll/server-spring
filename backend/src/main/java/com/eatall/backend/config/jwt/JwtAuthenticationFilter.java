package com.eatall.backend.config.jwt;

import com.eatall.backend.apiPayload.code.status.ErrorStatus;
import com.eatall.backend.config.redis.RedisKeyPrefix;
import com.eatall.backend.config.logging.ApiAccessLogFilter;
import com.eatall.backend.config.redis.RedisUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.util.ObjectUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.GenericFilterBean;

import java.io.IOException;

@Slf4j
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends GenericFilterBean {
    /**
     * 헤더의 토큰을 쓸 수 없을 때(형식 오류·서명 불일치·만료·로그아웃) 그 사유(ErrorStatus)를 담는 요청 속성.
     * JwtAuthenticationEntryPoint가 이 값으로 401 본문 code를 정하고,
     * SecurityConfig는 이 값이 있으면 permitAll 경로 일부도 401로 막는다(#132).
     */
    public static final String TOKEN_ERROR_ATTRIBUTE = "exception";

    private final JwtTokenProvider jwtTokenProvider;
    private final RedisUtil redisUtil;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain filterChain)
            throws IOException, ServletException {
        //JWT 및 url 추출
        HttpServletRequest httpRequest = (HttpServletRequest) request;

        // 토큰 원문은 로그에 남기지 않음 (로그는 Grafana에서 조회 가능)
        String jwt = resolveToken(httpRequest);

        String requestURI = httpRequest.getRequestURI();

        //validateToken으로 토큰 유효성 검사
        ErrorStatus tokenError = StringUtils.hasText(jwt) ? jwtTokenProvider.getTokenError(jwt) : null;
        if (tokenError != null) {
            // 보호된 API면 JwtAuthenticationEntryPoint가 이 사유로 401 응답
            request.setAttribute(TOKEN_ERROR_ATTRIBUTE, tokenError);
        } else if (StringUtils.hasText(jwt)) {
            // Redis 에 해당 accessToken 이 블랙리스트로 등록되어 있는지 확인
            String isLogout = redisUtil.get(RedisKeyPrefix.LOGOUT.with(jwt));

            if (ObjectUtils.isEmpty(isLogout)) {
                // 토큰에서 권한 추출하고, SecurityContext에 저장
                Authentication authentication = jwtTokenProvider.getAuthentication(jwt);
                SecurityContextHolder.getContext().setAuthentication(authentication);
                request.setAttribute(ApiAccessLogFilter.USER_ID_ATTRIBUTE, authentication.getName());
                log.debug("Security Context에 '{}' 인증 정보를 저장했습니다, uri: {}", authentication.getName(), requestURI);
            } else {
                log.debug("이미 로그아웃된 토큰입니다, uri: {}", requestURI);
                request.setAttribute(TOKEN_ERROR_ATTRIBUTE, ErrorStatus.ALREADY_LOGGED_OUT);
            }
        }else{
            log.debug("유효한 JWT 토큰이 없습니다, uri: {}", requestURI);
        }

        filterChain.doFilter(request, response);
    }

    // Request Header에서 토큰 정보 추출
    private String resolveToken(HttpServletRequest request) {
        String bearerToken = request.getHeader("Authorization");
        if (StringUtils.hasText(bearerToken) && bearerToken.startsWith("Bearer")) {
            return bearerToken.substring(7).trim();
        }
        return null;
    }
}