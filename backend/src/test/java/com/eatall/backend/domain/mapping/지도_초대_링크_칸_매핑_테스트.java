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
 * #201 새 표 map_invite_link·map_member_ban을 운영과 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(엔티티_enum_칸_매핑_테스트와 같은 방식).
 * 지도 삭제·회원 탈퇴 코드를 고치지 않고 외래 키 ON DELETE CASCADE에 기대므로, 그 설정이 빠지면 여기서 실패한다.
 * 만든 DDL은 build/schema-check/map-invite-link-mysql.sql에 남긴다(대표 확인용 CREATE 문 근거).
 */
@DisplayName("지도 초대 링크·강퇴 기록 표 - MySQL 방언 (#201)")
class 지도_초대_링크_칸_매핑_테스트 {

    private static final Path DDL_FILE = Path.of("build", "schema-check", "map-invite-link-mysql.sql");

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
    @DisplayName("map_invite_link: token varchar(64) NOT NULL 유일, expires_at NOT NULL, disabled_at NULL 허용, enum 칸 없음")
    void 초대_링크_표_칸() {
        Table table = table("map_invite_link");

        assertThat(sqlType(table, "token")).isEqualTo("varchar(64)");
        assertThat(column(table, "token").isNullable()).isFalse();
        assertThat(uniqueKeyColumns(table)).contains(List.of("token"));
        assertThat(sqlType(table, "expires_at")).startsWith("datetime");
        assertThat(column(table, "expires_at").isNullable()).isFalse();
        assertThat(column(table, "disabled_at").isNullable()).isTrue();
        assertThat(column(table, "map_id").isNullable()).isFalse();
        assertThat(column(table, "created_by_id").isNullable()).isFalse();
        assertThat(table.getColumns()).noneMatch(c -> c.getSqlType(metadata).toLowerCase(Locale.ROOT).startsWith("enum"));
    }

    @Test
    @DisplayName("map_member_ban: (map_id, user_id) 유일, 두 칸 NOT NULL")
    void 강퇴_기록_표_칸() {
        Table table = table("map_member_ban");

        assertThat(uniqueKeyColumns(table)).contains(List.of("map_id", "user_id"));
        assertThat(column(table, "map_id").isNullable()).isFalse();
        assertThat(column(table, "user_id").isNullable()).isFalse();
    }

    @Test
    @DisplayName("두 표의 외래 키 4개가 모두 ON DELETE CASCADE다(지도 삭제·회원 탈퇴가 막히지 않게)")
    void 외래_키_cascade() throws Exception {
        assertThat(cascadeTargets("map_invite_link")).containsExactlyInAnyOrder("map_id->map", "created_by_id->users");
        assertThat(cascadeTargets("map_member_ban")).containsExactlyInAnyOrder("map_id->map", "user_id->users");

        String ddl = exportDdl().toLowerCase(Locale.ROOT);
        assertThat(ddl).contains("create table map_invite_link");
        assertThat(ddl).contains("create table map_member_ban");
        assertThat(ddl.lines().filter(l -> l.contains("alter table map_invite_link") || l.contains("alter table map_member_ban"))
                .filter(l -> l.contains("foreign key"))
                .collect(Collectors.toList()))
                .hasSize(4)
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
                .filter(l -> l.toLowerCase(Locale.ROOT).contains("map_invite_link") || l.toLowerCase(Locale.ROOT).contains("map_member_ban"))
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
