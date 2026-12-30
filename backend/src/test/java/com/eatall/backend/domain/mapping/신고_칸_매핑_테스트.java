package com.eatall.backend.domain.mapping;

import jakarta.persistence.Entity;
import org.hibernate.annotations.OnDeleteAction;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.ForeignKey;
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
 * #204 새 표 report를 운영과 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(사용자_차단_칸_매핑_테스트와 같은 방식).
 * - 종류·이유·상태·조치는 enum이 아니라 varchar(#133 위험 방지, 이유를 더해도 DB가 거절하지 않게).
 * - 신고자(reporter_id)는 null 허용 + 외래 키 ON DELETE SET NULL(탈퇴해도 운영 기록 보존, 정리 코드와 이중 대비).
 * - 대상 번호·대상 사용자·처리자는 외래 키 없음(대상이 지워져도 기록이 남아야 함).
 * 만든 DDL은 build/schema-check/report-mysql.sql에 남긴다(대표 확인용 CREATE 문 근거).
 */
@DisplayName("신고 표 - MySQL 방언 (#204)")
class 신고_칸_매핑_테스트 {

    private static final Path DDL_FILE = Path.of("build", "schema-check", "report-mysql.sql");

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
    @DisplayName("종류·이유·상태·조치는 varchar(길이 20·30·20·30), enum 칸 없음")
    void 글자_칸() {
        Table table = table("report");

        assertThat(sqlType(table, "target_type")).isEqualTo("varchar(20)");
        assertThat(sqlType(table, "reason")).isEqualTo("varchar(30)");
        assertThat(sqlType(table, "status")).isEqualTo("varchar(20)");
        assertThat(sqlType(table, "action")).isEqualTo("varchar(30)");
        assertThat(sqlType(table, "detail")).isEqualTo("varchar(500)");
        assertThat(sqlType(table, "admin_memo")).isEqualTo("varchar(500)");
        assertThat(sqlType(table, "target_snapshot")).isEqualTo("text");
        assertThat(table.getColumns()).noneMatch(c -> c.getSqlType(metadata).toLowerCase(Locale.ROOT).startsWith("enum"));
    }

    @Test
    @DisplayName("NOT NULL은 종류·대상 번호·이유·상태·신고 시각, 신고자·대상 사용자·처리 칸은 null 허용")
    void null_허용() {
        Table table = table("report");

        for (String notNull : List.of("target_type", "target_id", "reason", "status", "reported_at")) {
            assertThat(column(table, notNull).isNullable()).as(notNull).isFalse();
        }
        for (String nullable : List.of("reporter_id", "target_user_id", "detail", "target_snapshot",
                "action", "admin_memo", "processed_by", "processed_at")) {
            assertThat(column(table, nullable).isNullable()).as(nullable).isTrue();
        }
    }

    @Test
    @DisplayName("유일 (reporter_id, target_type, target_id), 인덱스 (status, reported_at)·(target_type, target_id)")
    void 유일_제약과_인덱스() {
        Table table = table("report");

        assertThat(table.getUniqueKeys().values().stream()
                .map(UniqueKey::getColumns)
                .map(cols -> cols.stream().map(Column::getName).collect(Collectors.toList())))
                .contains(List.of("reporter_id", "target_type", "target_id"));
        assertThat(table.getIndexes().values().stream()
                .map(index -> index.getColumns().stream().map(Column::getName).collect(Collectors.toList())))
                .contains(List.of("status", "reported_at"), List.of("target_type", "target_id"));
    }

    @Test
    @DisplayName("외래 키는 reporter_id → users 하나뿐이고 ON DELETE SET NULL이다(탈퇴가 막히지 않고 신고 기록은 남음)")
    void 신고자_외래_키_set_null() throws Exception {
        List<ForeignKey> fks = List.copyOf(table("report").getForeignKeys().values());
        assertThat(fks).hasSize(1);
        assertThat(fks.get(0).getColumns().get(0).getName()).isEqualTo("reporter_id");
        assertThat(fks.get(0).getReferencedTable().getName()).isEqualTo("users");
        assertThat(fks.get(0).getOnDeleteAction()).isEqualTo(OnDeleteAction.SET_NULL);

        String ddl = exportDdl().toLowerCase(Locale.ROOT);
        assertThat(ddl).contains("create table report");
        assertThat(ddl.lines().filter(l -> l.contains("alter table report")).filter(l -> l.contains("foreign key"))
                .collect(Collectors.toList()))
                .hasSize(1)
                .allMatch(l -> l.contains("on delete set null"));
    }

    private static String exportDdl() throws Exception {
        List<String> ours = new SchemaCreatorImpl(registry).generateCreationCommands(metadata, false).stream()
                .filter(l -> l.toLowerCase(Locale.ROOT).matches("(?s).*\\b(table|on) report\\b.*"))
                .map(l -> l + ";")
                .collect(Collectors.toList());
        Files.createDirectories(DDL_FILE.getParent());
        Files.write(DDL_FILE, ours, StandardCharsets.UTF_8);
        return String.join("\n", ours);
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
