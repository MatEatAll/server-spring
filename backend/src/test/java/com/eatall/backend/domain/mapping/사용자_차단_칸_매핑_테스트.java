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
import org.hibernate.mapping.UniqueKey;
import org.hibernate.tool.schema.internal.SchemaCreatorImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.orm.jpa.hibernate.SpringImplicitNamingStrategy;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * #204 새 표 user_block을 운영과 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(지도_초대_링크_칸_매핑_테스트와 같은 방식).
 * 회원 탈퇴가 막히지 않도록 외래 키 2개가 ON DELETE CASCADE인지 확인하고(탈퇴 정리 코드와 이중 대비),
 * 만든 DDL은 build/schema-check/user-block-mysql.sql에 남긴다(대표 확인용 CREATE 문 근거).
 */
@DisplayName("사용자 차단 표 - MySQL 방언 (#204)")
class 사용자_차단_칸_매핑_테스트 {

    private static final Path DDL_FILE = Path.of("build", "schema-check", "user-block-mysql.sql");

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
    @DisplayName("user_block: (blocker_id, blocked_id) 유일, 두 칸 bigint NOT NULL, enum 칸 없음")
    void 차단_표_칸() {
        Table table = table("user_block");

        assertThat(uniqueKeyColumns(table)).contains(List.of("blocker_id", "blocked_id"));
        assertThat(column(table, "blocker_id").isNullable()).isFalse();
        assertThat(column(table, "blocked_id").isNullable()).isFalse();
        assertThat(sqlType(table, "blocker_id")).isEqualTo("bigint");
        assertThat(sqlType(table, "blocked_id")).isEqualTo("bigint");
        assertThat(sqlType(table, "created_at")).startsWith("datetime");
        assertThat(table.getColumns()).noneMatch(c -> c.getSqlType(metadata).toLowerCase(Locale.ROOT).startsWith("enum"));
    }

    @Test
    @DisplayName("blocked_id에 인덱스가 있다(알림 받는 사람 고르기·차단당한 사람 탈퇴 정리용)")
    void 차단당한_사람_인덱스() {
        Table table = table("user_block");

        assertThat(table.getIndexes().values().stream()
                .map(index -> index.getColumns().stream().map(Column::getName).collect(Collectors.toList())))
                .contains(List.of("blocked_id"));
    }

    @Test
    @DisplayName("외래 키 2개가 모두 users를 가리키고 ON DELETE CASCADE다(회원 탈퇴가 막히지 않게)")
    void 외래_키_cascade() throws Exception {
        assertThat(cascadeTargets("user_block")).containsExactlyInAnyOrder("blocker_id->users", "blocked_id->users");

        String ddl = exportDdl().toLowerCase(Locale.ROOT);
        assertThat(ddl).contains("create table user_block");
        assertThat(ddl.lines().filter(l -> l.contains("alter table user_block"))
                .filter(l -> l.contains("foreign key"))
                .collect(Collectors.toList()))
                .hasSize(2)
                .allMatch(l -> l.contains("on delete cascade"));
    }

    private static List<String> cascadeTargets(String tableName) {
        return table(tableName).getForeignKeys().values().stream()
                .filter(fk -> fk.getOnDeleteAction() == org.hibernate.annotations.OnDeleteAction.CASCADE)
                .map(fk -> fk.getColumns().get(0).getName() + "->" + fk.getReferencedTable().getName())
                .collect(Collectors.toList());
    }

    private static String exportDdl() throws Exception {
        List<String> ours = new SchemaCreatorImpl(registry).generateCreationCommands(metadata, false).stream()
                .filter(l -> l.toLowerCase(Locale.ROOT).contains("user_block"))
                .map(l -> l + ";")
                .collect(Collectors.toList());
        Files.createDirectories(DDL_FILE.getParent());
        Files.write(DDL_FILE, ours, StandardCharsets.UTF_8);
        return String.join("\n", ours);
    }

    private static List<List<String>> uniqueKeyColumns(Table table) {
        return table.getUniqueKeys().values().stream()
                .map(UniqueKey::getColumns)
                .map(cols -> cols.stream().map(Column::getName).collect(Collectors.toList()))
                .collect(Collectors.toList());
    }

    private static String sqlType(Table table, String columnName) {
        return column(table, columnName).getSqlType(metadata).toLowerCase(Locale.ROOT);
    }

    private static Column column(Table table, String columnName) {
        Column column = table.getColumn(new Column(columnName));
        assertThat(column).as("칸 없음: %s.%s", table.getName(), columnName).isNotNull();
        return column;
    }

    private static Table table(String tableName) {
        return metadata.collectTableMappings().stream()
                .filter(t -> t.getName().equalsIgnoreCase(tableName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("표 없음: " + tableName));
    }
}
