package com.eatall.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableAsync;

/*
* JPA Auditing 활성화, @CreatedDate, @LastModifiedDate, @CreatedBy, @LastModifiedBy 등 Auditing 관련 어노테이션 동작 지원
* */
@SpringBootApplication
@EnableJpaAuditing
@EnableAsync
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

}
