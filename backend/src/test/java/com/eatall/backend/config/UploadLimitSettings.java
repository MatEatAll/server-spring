package com.eatall.backend.config;

import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.util.unit.DataSize;

import java.util.Properties;

/**
 * 운영 설정(src/main/resources/application.yaml)에서 업로드 한도 키만 꺼내 준다 (#186).
 * 테스트 설정(src/test/resources/application.yml)에는 multipart 한도가 없어서,
 * 테스트가 운영 값으로 돌도록 이 값을 @DynamicPropertySource로 넣는다.
 * 다른 키(비밀 값 포함)는 읽어도 꺼내거나 출력하지 않는다.
 */
public final class UploadLimitSettings {

    public static final String MAX_FILE_SIZE = "spring.servlet.multipart.max-file-size";
    public static final String MAX_REQUEST_SIZE = "spring.servlet.multipart.max-request-size";
    public static final String MAX_SWALLOW_SIZE = "server.tomcat.max-swallow-size";
    public static final String REVIEW_FILE_SIZE = "file.review-upload.max-file-size";

    private static final Properties MAIN = load();

    private UploadLimitSettings() {
    }

    private static Properties load() {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource("application.yaml"));
        Properties all = factory.getObject();
        Properties limits = new Properties();
        for (String key : new String[]{MAX_FILE_SIZE, MAX_REQUEST_SIZE, MAX_SWALLOW_SIZE, REVIEW_FILE_SIZE}) {
            if (all != null && all.getProperty(key) != null) {
                limits.setProperty(key, all.getProperty(key));
            }
        }
        return limits;
    }

    /** 운영 설정의 원래 문자열 값 (없으면 null). */
    public static String raw(String key) {
        return MAIN.getProperty(key);
    }

    /** 운영 설정 값을 크기로 읽는다 (없으면 null). */
    public static DataSize size(String key) {
        String value = raw(key);
        return value == null ? null : DataSize.parse(value);
    }
}
