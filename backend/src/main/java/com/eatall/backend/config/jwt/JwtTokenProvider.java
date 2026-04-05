package com.eatall.backend.config.jwt;

import io.jsonwebtoken.*;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.security.Key;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Slf4j
@Component
public class JwtTokenProvider implements InitializingBean {

    private Key key;
    private final String secretKey;
    private final long atExpireTimeInMilliseconds;
    private final long rtExpireTimeInMilliseconds;

    /*
    * application.yml에서 secret 값 가져와서 key에 저장
    * */
    public JwtTokenProvider(
            @Value("${jwt.secret}") String secretKey,
            @Value("${jwt.access-token-expire-time}") long atExpireInSeconds,
            @Value("${jwt.refresh-token-expire-time}") long rtExpireInSeconds
    ) {
        this.secretKey = secretKey;
        this.atExpireTimeInMilliseconds = atExpireInSeconds * 1000;
        this.rtExpireTimeInMilliseconds = rtExpireInSeconds * 1000;
    }

    @Override
    public void afterPropertiesSet() {
        byte[] keyBytes = Decoders.BASE64.decode(secretKey);
        this.key = Keys.hmacShaKeyFor(keyBytes);
    }

    /*
     * Authentication 객체의 권한 정보를 이용해서 토큰을 생성하는 메서드
     * */
    public JwtToken generateToken(Long userId, List<String> roles) {
        String authorities = String.join(",", roles);

        // 만료시간 설정
        long now = System.currentTimeMillis();
        Date accessTokenExpireAt = new Date(now + this.atExpireTimeInMilliseconds);
        Date refreshTokenExpireAt = new Date(now + this.rtExpireTimeInMilliseconds);

        //Access Token 생성, claim에는 인증시 부여한 권한을 저장
        String accessToken = Jwts.builder()
                .setSubject(String.valueOf(userId))
                .claim("auth", authorities)
                .setId(UUID.randomUUID().toString())
                .signWith(key, SignatureAlgorithm.HS512)
                .setExpiration(accessTokenExpireAt)
                .compact();

        // Refresh Token 생성
        String refreshToken = Jwts.builder()
                .setSubject(String.valueOf(userId))
                .setId(UUID.randomUUID().toString())
                .signWith(key, SignatureAlgorithm.HS512) //디코딩한 secret 값을 다시 암호화해서 주입
                .setExpiration(refreshTokenExpireAt)
                .compact();

        return JwtToken.builder()
                .accessToken(accessToken)
                .refreshToken(refreshToken)
                .accessTokenExpireAt(accessTokenExpireAt)
                .refreshTokenExpireAt(refreshTokenExpireAt)
                .build();
    }

    // JWT를 Authentication 객체로 변환하는 메서드
    public Authentication getAuthentication(String accessToken) {
        // access token에서 claim 가져옴
        Claims claims = parseClaims(accessToken);

        List<SimpleGrantedAuthority> authorities = Arrays.stream(
                        claims.get("auth", String.class).split(","))
                .map(SimpleGrantedAuthority::new)
                .toList();

        User user = new User(claims.getSubject(), "", authorities);

        return new UsernamePasswordAuthenticationToken(user, accessToken, authorities);
    }

    // 토큰 정보를 검증하는 메서드

    public boolean validateToken(String token) {
        try {
            Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(token);
            return true;
        } catch (SecurityException | MalformedJwtException e) {
            log.info("잘못된 JWT 서명입니다.");
            throw new RuntimeException("error", e);
        } catch (ExpiredJwtException e) {
            log.info("만료된 JWT 토큰입니다.");
            throw new RuntimeException("error", e);
        } catch (UnsupportedJwtException e) {
            log.info("지원되지 않는 JWT 토큰입니다.");
            throw new RuntimeException("error", e);
        } catch (IllegalArgumentException e) {
            log.info("JWT 토큰이 잘못되었습니다.");
            throw new RuntimeException("error", e);
        }
    }

    /*
    * 토큰 만료 검증
    * */
    public boolean isExpired(String token) {
        Claims claims = parseClaims(token);
        return claims.getExpiration().before(new Date());
    }

    public Long getExpiration(String accessToken) {
        // accessToken 남은 유효시간
        Date expiration = parseClaims(accessToken).getExpiration();
        // 현재 시간
        Long now = new Date().getTime();
        return (expiration.getTime() - now);
    }

    // accessToken
    private Claims parseClaims(String accessToken) {
        try {
            return Jwts.parserBuilder()
                    .setSigningKey(key)
                    .build()
                    .parseClaimsJws(accessToken)
                    .getBody();
        } catch (ExpiredJwtException e) {

            return e.getClaims();
        }
    }

    public Long extractUserIdFromAccessToken(String accessToken){
        if (StringUtils.hasText(accessToken) && accessToken.startsWith("Bearer ")) {
            return Long.parseLong(parseClaims(accessToken.substring(7)).getSubject());
        }
        return null;
    }

    public Long extractUserIdFromRefreshToken(String refreshToken) {
        if (StringUtils.hasText(refreshToken)) {
            return Long.parseLong(parseClaims(refreshToken).getSubject());
        }
        return null;
    }
}