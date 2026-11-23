package com.eatall.backend.config.security;

import com.eatall.backend.config.jwt.*;
import com.eatall.backend.config.redis.RedisUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.filter.CorsFilter;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {
    private final JwtTokenProvider jwtTokenProvider;
    private final RedisUtil redisUtil;
    private final CorsFilter corsFilter;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    /*
     * BCryptPasswordEncoder()는 PasswordEncode의 구현체 중 하나
     * BCrtpy 해시 알고리즘을 사용하여 비밀번호 암호화
     * */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /*
     * 일반 API용 filter chain
     * */
    @Bean
    @Order(0)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/reviews/**",
                                "/api/user/search",
                                "/api/user/fcm-token"
                        ).hasAnyRole("USER", "ADMIN")

                        .requestMatchers(
                                "/api/swagger-ui/**",
                                "/api/swagger-ui.html",
                                "/api/v3/api-docs/**",
                                "/api/swagger-resources/**",
                                "/api/webjars/**",
                                "/api/map/**",
                                "/api/markers/**",
                                "/api/token/public-key",
                                "/api/token/refresh",
                                "/api/token/logout",
                                "/api/user/authorize",
                                "/api/user/verification",
                                "/api/test"
                        ).permitAll()
                        .anyRequest().authenticated()

                )
                .addFilterBefore(corsFilter, UsernamePasswordAuthenticationFilter.class)
                .with(new JwtSecurityConfig(jwtTokenProvider, redisUtil), Customizer.withDefaults())
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .accessDeniedHandler(jwtAccessDeniedHandler)
                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                )
                .csrf(csrf -> csrf.disable())
                .sessionManagement(sessionManagement ->
                        sessionManagement.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                );
        return http.build();
    }

    /*
    * 관리자 웹용 filter chain
    * */
    @Bean
    @Order(1)
    public SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/admin/**")
                .authorizeHttpRequests(auth -> auth
//                        .requestMatchers(
//                                "/admin/**"
//                        ).hasRole("ADMIN")
//                        .anyRequest().authenticated()

                        .requestMatchers("/admin/login"
                        ).permitAll()
                        .requestMatchers("/admin/test-token").hasRole("ADMIN")
                )
                .addFilterBefore(corsFilter, UsernamePasswordAuthenticationFilter.class)
                .with(new JwtSecurityConfig(jwtTokenProvider, redisUtil), Customizer.withDefaults())
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .accessDeniedHandler(jwtAccessDeniedHandler)
                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                )
                .formLogin(formLogin -> formLogin.disable())
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
        return http.build();
    }

    /*
     * 기본 요청에 대한 filter chain
     * */
    @Bean
    @Order(2)
    public SecurityFilterChain defaultFilterChain(HttpSecurity http) throws Exception{

        return http
                .securityMatcher("/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/swagger-resources/**",
                                "/webjars/**",
                                "/ws/chat",
                                "/ws/chat/**",
                                "/error",
                                "/actuator/**",
                                "/index.html"
                        ).permitAll()
                        .anyRequest().denyAll()
                )
                .csrf(csrf->csrf.disable())
                .build();
    }

    @Profile("loadtest & !prod")
    @Bean
    @Order(-1) // 가장 먼저 매칭되도록 우선순위 최상위
    public SecurityFilterChain testActuatorFilterChain(HttpSecurity http) throws Exception {

        http
                .securityMatcher("/actuator/**")
                .authorizeHttpRequests(auth -> auth
                        .anyRequest().permitAll()
                )
                .csrf(csrf -> csrf.disable());

        return http.build();
    }
}
