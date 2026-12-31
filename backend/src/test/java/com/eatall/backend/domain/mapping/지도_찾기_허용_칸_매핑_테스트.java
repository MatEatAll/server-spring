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
 * #221 map.discoverable 칸을 운영 DB와 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(지도_썸네일_칸_매핑_테스트와 같은 방식).
 * 배포 때 ddl-auto: update가 이 칸을 추가하면 기존 지도는 DB 기본값(false)으로 채워져야 하고(기존 지도가 갑자기 노출되지 않게),
 * PR을 되돌려 옛 코드가 이 칸 없이 INSERT해도 실패하지 않아야 한다. 그래서 NOT NULL + DB 기본값 false.
 * H2(create-drop) 테스트로는 '옛 행이 남은 DB'를 재현할 수 없어 칸 정의로 확인한다.
 */
@DisplayName("지도 찾기 허용 칸 매핑 - MySQL 방언 (#221)")
class 지도_찾기_허용_칸_매핑_테스트 {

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

    private Column discoverableColumn() {
        Table table = metadata.collectTableMappings().stream()
                .filter(t -> t.getName().equalsIgnoreCase("map"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("표 없음: map"));
        Column column = table.getColumn(new Column("discoverable"));
        assertThat(column).as("칸 없음: map.discoverable").isNotNull();
        return column;
    }

    @Test
    @DisplayName("MySQL에서 map.discoverable 칸은 bit이고 NOT NULL이다 (enum 칸 아님)")
    void discoverable은_bit_NOT_NULL() {
        Column column = discoverableColumn();

        assertThat(column.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("bit");
        assertThat(column.isNullable()).isFalse();
    }

    @Test
    @DisplayName("map.discoverable 칸의 DB 기본값은 false다 (기존 지도는 꺼짐, 되돌린 옛 코드의 지도 만들기도 성공)")
    void discoverable_DB_기본값은_false() {
        assertThat(discoverableColumn().getDefaultValue()).isEqualTo("false");
    }
}
