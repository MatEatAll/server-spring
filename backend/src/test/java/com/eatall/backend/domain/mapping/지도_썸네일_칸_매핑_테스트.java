package com.eatall.backend.domain.mapping;

import jakarta.persistence.Entity;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.Table;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.orm.jpa.hibernate.SpringImplicitNamingStrategy;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #197 map.thumbnail_url 칸을 운영 DB와 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(엔티티_enum_칸_매핑_테스트와 같은 방식).
 * 기존 행에 영향이 없도록 null 허용이어야 하고, 대표 실행용 SQL(VARCHAR(255) NULL)과 길이가 같아야
 * ddl-auto: update가 칸을 다시 바꾸지 않는다.
 */
@DisplayName("지도 대표 사진 칸 매핑 - MySQL 방언 (#197)")
class 지도_썸네일_칸_매핑_테스트 {

    private static StandardServiceRegistry registry;
    private static Metadata metadata;

    @BeforeAll
    static void buildMetadata() {
        registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", "false")
                .build();
        MetadataSources sources = new MetadataSources(registry);
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        scanner.findCandidateComponents("com.eatall.backend.domain")
                .forEach(bean -> sources.addAnnotatedClassName(bean.getBeanClassName()));
        metadata = sources.getMetadataBuilder()
                .applyImplicitNamingStrategy(new SpringImplicitNamingStrategy())
                .applyPhysicalNamingStrategy(new CamelCaseToUnderscoresNamingStrategy())
                .build();
    }

    @AfterAll
    static void closeRegistry() {
        StandardServiceRegistryBuilder.destroy(registry);
    }

    @Test
    @DisplayName("MySQL에서 map.thumbnail_url 칸은 varchar(255)이고 null을 허용한다")
    void thumbnail_url은_varchar_255_null_허용() {
        Table table = metadata.collectTableMappings().stream()
                .filter(t -> t.getName().equalsIgnoreCase("map"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("표 없음: map"));
        Column column = table.getColumn(new Column("thumbnail_url"));

        assertThat(column).as("칸 없음: map.thumbnail_url").isNotNull();
        assertThat(column.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(255)");
        assertThat(column.isNullable()).isTrue();
    }
}
