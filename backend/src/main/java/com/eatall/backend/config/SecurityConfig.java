package com.eatall.backend.config;

import com.eatall.backend.config.jwt.*;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.builders.WebSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configuration.WebSecurityConfiguration;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.firewall.HttpFirewall;
import org.springframework.security.web.firewall.StrictHttpFirewall;
import org.springframework.web.filter.CorsFilter;

import java.util.List;

@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig{
    private final JwtTokenProvider jwtTokenProvider;
    private final CorsFilter corsFilter;
    private final JwtAccessDeniedHandler jwtAccessDeniedHandler;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;

    private static final String[] SWAGGER_WHITELIST = {
            "/swagger-ui/**",
            "/v3/api-docs/**",
            "/swagger-resources/**",
            "/swagger-ui.html",
            "/webjars/**",
            "/error"
    };

    /*
     * BCryptPasswordEncoder()는 PasswordEncode의 구현체 중 하나
     * BCrtpy 해시 알고리즘을 사용하여 비밀번호 암호화
     * */
    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /*
    * Swagger UI 등에서 이중 슬래시(//)가 포함된 URL 요청을 허용하기 위해 사용
    * */
//    @Bean
//    public HttpFirewall httpFirewall(){
//        StrictHttpFirewall firewall = new StrictHttpFirewall();
//        firewall.setAllowUrlEncodedDoubleSlash(true); // "//" 허용
//        firewall.setAllowedHttpMethods(List.of(
//                "GET", "POST", "PUT", "DELETE", "OPTIONS", "HEAD", "PATCH", "PROPFIND"  // ✅ PROPFIND 허용 추가
//        ));
//        return firewall;
//    }

    @Bean
    public UserDetailsService userDetailsService() {
        // 비밀번호 인코딩 방식: {noop}은 평문 비밀번호를 사용할 때 사용하는 접두어
        User.UserBuilder user = User.builder().passwordEncoder(password -> "{noop}" + password);

        InMemoryUserDetailsManager manager = new InMemoryUserDetailsManager();

        // 사용자 추가 (user와 admin)
        manager.createUser(user.username("user").password("password").roles("USER").build());
        manager.createUser(user.username("admin").password("password").roles("USER", "ADMIN").build());

        return manager;
    }

    /*
    * 기본 요청에 대한 filter chain
    * */

    @Bean
    @Order(0)
    public SecurityFilterChain defaultFilterChain(HttpSecurity http) throws Exception{
//        http
//                .authorizeHttpRequests(authorize -> authorize
//
//                        .requestMatchers(
//                                "/v3/api-docs/**",
//                                "/swagger-ui/**",
//                                "/swagger-ui.html",
//                                "/swagger-resources/**",
//                                "/webjars/**",
//                                "/error"
//                        ).permitAll()
//                        .anyRequest().authenticated()
//                )
//                .csrf(csrf -> csrf.disable());
//        return http.build();
        
        return http
                .securityMatcher(SWAGGER_WHITELIST)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }

    /*
    * 일반 API용 filter chain
    * */
    @Bean
    @Order(1)
    public SecurityFilterChain apiFilterChain(HttpSecurity http) throws Exception {
        http
                .securityMatcher("/api/**")
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(
                                "/api/map/**"
                        ).hasAnyRole("USER","ADMIN")

                        .requestMatchers(
                                "/api/token/public-key",
                                "/api/token/refresh",
                                "/api/user/authorize",
                                "/api/user/verification"
                        ).permitAll()
                        .anyRequest().authenticated()
                )
                .with(new JwtSecurityConfig(jwtTokenProvider), Customizer.withDefaults())
                .exceptionHandling(exceptionHandling -> exceptionHandling
                        .accessDeniedHandler(jwtAccessDeniedHandler)
                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                )
                .csrf(csrf->csrf.disable())
                .sessionManagement(sessionManagement ->
                        sessionManagement.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                );
        return http.build();
    }

//    /*
//    * 관리자 웹용 filter chain
//    * */
//    @Bean
//    @Order(2)
//    public SecurityFilterChain adminFilterChain(HttpSecurity http) throws Exception {
//        http
//                .securityMatcher("/admin/**")
//                .authorizeHttpRequests(auth -> auth
//                        .requestMatchers("/admin/**").hasRole("ADMIN")
//                        .anyRequest().authenticated()
//                )
//                .addFilterBefore(corsFilter, UsernamePasswordAuthenticationFilter.class)
//                .with(new JwtSecurityConfig(jwtTokenProvider), Customizer.withDefaults())
//                .exceptionHandling(exceptionHandling -> exceptionHandling
//                        .accessDeniedHandler(jwtAccessDeniedHandler)
//                        .authenticationEntryPoint(jwtAuthenticationEntryPoint)
//                )
//                .csrf(csrf -> csrf.disable())
//                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS));
//        return http.build();
//    }
}