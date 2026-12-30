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
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영 DB와 같은 MySQL 방언으로 엔티티 칸 정의를 DB 연결 없이 만들어 본다.
 * Hibernate 6.6은 @Enumerated(EnumType.STRING)만 있는 필드를 MySQL enum(...) 칸으로 만들고,
 * ddl-auto: update는 enum 값 목록 차이를 고치지 않는다. 그래서 enum에 값을 더하면 운영 저장이 실패한다(#133).
 * 칸을 글자 칸으로 만들려면 @JdbcTypeCode(SqlTypes.VARCHAR)가 필요하다(@Column(length)만으로는 enum 그대로).
 */
@DisplayName("엔티티 enum 칸 매핑 - MySQL 방언 (#133)")
class 엔티티_enum_칸_매핑_테스트 {

    /**
     * 아직 MySQL enum 칸으로 만들어지는 칸(#133 2차 설계 §6). 별도 이슈에서 varchar로 바꾸며 줄여 간다.
     * 여기에 새 칸을 더하지 말고 @JdbcTypeCode(SqlTypes.VARCHAR) + @Column(length = ...)로 매핑한다.
     */
    private static final Set<String> 범위_밖_enum_칸 = Set.of(
            "chat_messages.sender_type",
            "chat_messages.type",
            "map.default_authority",
            "map.group_category",
            "map.location_category",
            "map_invitation.status",
            "map_participation.authority",
            "map_participation.role",
            "marker.food_category",
            "notifications.type",
            "users.custom_image_type",
            "users.provider",
            "users.role_name"
    );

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

    private static Column column(String tableName, String columnName) {
        Table table = metadata.collectTableMappings().stream()
                .filter(t -> t.getName().equalsIgnoreCase(tableName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("표 없음: " + tableName));
        Column column = table.getColumn(new Column(columnName));
        assertThat(column).as("칸 없음: %s.%s", tableName, columnName).isNotNull();
        return column;
    }

    @Test
    @DisplayName("MySQL에서 review_category.tag 칸은 varchar(50)이고 null을 허용한다")
    void 리뷰_태그_칸은_varchar50() {
        Column tag = column("review_category", "tag");

        assertThat(tag.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(50)");
        assertThat(tag.isNullable()).isTrue();
    }

    @Test
    @DisplayName("MySQL에서 user_terms_agreement.terms_type 칸은 varchar(30)이고 null을 허용하지 않는다 (#204)")
    void 약관_종류_칸은_varchar30() {
        Column termsType = column("user_terms_agreement", "terms_type");

        assertThat(termsType.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(30)");
        assertThat(termsType.isNullable()).isFalse();
        assertThat(column("user_terms_agreement", "version").getSqlType(metadata).toLowerCase(Locale.ROOT))
                .isEqualTo("varchar(50)");
    }

    @Test
    @DisplayName("MySQL에서 공지 새 칸은 null 허용 varchar이고 content는 여전히 text NOT NULL이다 (#214)")
    void 공지_칸_정의() {
        Column type = column("notices", "type");
        Column appVersion = column("notices", "app_version");
        Column content = column("notices", "content");

        assertThat(type.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(10)");
        assertThat(type.isNullable()).isTrue();
        assertThat(appVersion.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(20)");
        assertThat(appVersion.isNullable()).isTrue();
        // ddl-auto: update는 기존 칸의 null 허용 여부를 바꾸지 않는다 → 매핑만 nullable로 바꾸면 운영과 어긋난다(#214 설계 §4-2)
        assertThat(content.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("text");
        assertThat(content.isNullable()).isFalse();
    }

    @Test
    @DisplayName("MySQL에서 notice_changes 칸 정의 (#214)")
    void 공지_변화_칸_정의() {
        assertThat(column("notice_changes", "notice_id").isNullable()).isFalse();
        assertThat(column("notice_changes", "sort_order").isNullable()).isFalse();
        Column kind = column("notice_changes", "kind");
        assertThat(kind.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(10)");
        assertThat(kind.isNullable()).isFalse();
        Column text = column("notice_changes", "text");
        assertThat(text.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(40)");
        assertThat(text.isNullable()).isFalse();
        Column note = column("notice_changes", "note");
        assertThat(note.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(40)");
        assertThat(note.isNullable()).isTrue();
        for (String name : new String[]{"image_url", "image_dark_url"}) {
            Column image = column("notice_changes", name);
            assertThat(image.getSqlType(metadata).toLowerCase(Locale.ROOT)).isEqualTo("varchar(255)");
            assertThat(image.isNullable()).isTrue();
        }
    }

    @Test
    @DisplayName("허용 목록 밖에 MySQL enum 칸이 새로 생기지 않는다")
    void 새_enum_칸_금지() {
        Set<String> enumColumns = new TreeSet<>();
        for (Table table : metadata.collectTableMappings()) {
            for (Column column : table.getColumns()) {
                if (column.getSqlType(metadata).toLowerCase(Locale.ROOT).startsWith("enum")) {
                    enumColumns.add(table.getName().toLowerCase(Locale.ROOT) + "."
                            + column.getName().toLowerCase(Locale.ROOT));
                }
            }
        }

        assertThat(enumColumns)
                .as("MySQL enum 칸은 값을 더하면 운영 저장이 실패합니다(#133). "
                        + "@JdbcTypeCode(SqlTypes.VARCHAR) + @Column(length = ...)로 매핑하세요")
                .isSubsetOf(범위_밖_enum_칸);
    }
}
