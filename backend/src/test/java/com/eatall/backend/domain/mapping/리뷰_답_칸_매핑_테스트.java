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
 * #229 새 표 review_answer를 운영과 같은 MySQL 방언으로 DB 연결 없이 만들어 본다(지도_초대_링크_칸_매핑_테스트와 같은 방식).
 * - question·answer는 enum 칸이 아닌 varchar(50) NOT NULL(목록이 바뀌어도 칸 변경 불필요, #133 위험 회피).
 * - (review_id, question) 유일 제약, 외래 키 ON DELETE CASCADE.
 * - review 표 칸은 바뀌지 않는다(answers는 반대쪽 목록).
 * 만든 DDL은 build/schema-check/review-answer-mysql.sql에 남긴다(대표 수동 생성용 CREATE 문 근거).
 */
@DisplayName("리뷰 답 표 review_answer - MySQL 방언 (#229)")
class 리뷰_답_칸_매핑_테스트 {

    private static final Path DDL_FILE = Path.of("build", "schema-check", "review-answer-mysql.sql");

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
    @DisplayName("question·answer는 varchar(50) NOT NULL이고 enum 칸이 없다, review_id NOT NULL")
    void 칸_정의() {
        Table table = table("review_answer");

        assertThat(sqlType(table, "question")).isEqualTo("varchar(50)");
        assertThat(sqlType(table, "answer")).isEqualTo("varchar(50)");
        assertThat(column(table, "question").isNullable()).isFalse();
        assertThat(column(table, "answer").isNullable()).isFalse();
        assertThat(column(table, "review_id").isNullable()).isFalse();
        assertThat(table.getColumns()).noneMatch(c -> c.getSqlType(metadata).toLowerCase(Locale.ROOT).startsWith("enum"));
    }

    @Test
    @DisplayName("(review_id, question) 유일 제약 이름은 uk_review_answer_review_question")
    void 유일_제약() {
        Table table = table("review_answer");

        assertThat(table.getUniqueKeys().values().stream()
                .filter(uk -> uk.getName().equals("uk_review_answer_review_question"))
                .map(UniqueKey::getColumns)
                .map(cols -> cols.stream().map(Column::getName).collect(Collectors.toList())))
                .containsExactly(List.of("review_id", "question"));
    }

    @Test
    @DisplayName("외래 키 review_id → review는 ON DELETE CASCADE이고, review 표에는 새 칸이 없다")
    void 외래_키_cascade와_review_표_그대로() throws Exception {
        assertThat(table("review_answer").getForeignKeys().values().stream()
                .filter(fk -> fk.getOnDeleteAction() == org.hibernate.annotations.OnDeleteAction.CASCADE)
                .map(fk -> fk.getColumns().get(0).getName() + "->" + fk.getReferencedTable().getName()))
                .containsExactly("review_id->review");

        assertThat(table("review").getColumns().stream().map(Column::getName))
                .containsExactlyInAnyOrder("id", "created_at", "updated_at", "marker_id", "user_id", "content", "liked", "disliked");

        String ddl = exportDdl().toLowerCase(Locale.ROOT);
        assertThat(ddl).contains("create table review_answer");
        assertThat(ddl.lines().filter(l -> l.contains("alter table review_answer") && l.contains("foreign key")).toList())
                .hasSize(1)
                .allMatch(l -> l.contains("on delete cascade"));
    }

    private static String exportDdl() throws Exception {
        List<String> ours = new SchemaCreatorImpl(registry).generateCreationCommands(metadata, false).stream()
                .filter(l -> l.toLowerCase(Locale.ROOT).contains("review_answer"))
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
