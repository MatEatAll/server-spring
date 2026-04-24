package com.eatall.backend.config.swagger;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.filter.ForwardedHeaderFilter;

@Slf4j
@Configuration
public class SwaggerConfig {
    @Value("${spring.profiles.active:default}")
    private String activeProfile;

    /*
    * 스프링 애플리케이션에서 Custom HTTP Header를 인식하기 위함
    * */
    @Bean
    ForwardedHeaderFilter forwardedHeaderFilter() {
        return new ForwardedHeaderFilter();
    }

    @Bean
    public OpenAPI eatAllAPI() {
        Info info = new Info()
                .title("맛잇다 API 서버")
                .description("이 문서는 맛잇다 서버의 REST API 구조와 사용 방법을 설명합니다. 각 엔드포인트는 Swagger UI를 통해 테스트할 수 있으며, JWT 기반 인증 방식을 사용합니다.")
                .version("1.0.0");

        String jwtSchemeName = "JWT TOKEN";

        // API 요청헤더에 인증정보 포함
        SecurityRequirement securityRequirement = new SecurityRequirement().addList(jwtSchemeName);

        // SecuritySchemes 등록
        Components components = new Components()
                .addSecuritySchemes(jwtSchemeName, new SecurityScheme()
                        .name(jwtSchemeName)
                        .type(SecurityScheme.Type.HTTP) // HTTP 방식
                        .scheme("bearer")
                        .bearerFormat("JWT"));

        log.info("activeProfile: {}", activeProfile);

        //배포 환경에서 serverUrl -> '/api'로 설정
//        String serverUrl = ("dev".equals(activeProfile) || "release".equals(activeProfile)) ? "/api" : "";
        String serverUrl = "";
//        String serverUrl = "/api"; // 로컬 테스트 시 비활성화
//        String serverUrl = ""; // 레포 push 시 비활성화

        return new OpenAPI()
                .addServersItem(new Server().url(serverUrl).description("Swagger API"))
                .info(info)
                .addSecurityItem(securityRequirement)
                .components(components);
    }
}