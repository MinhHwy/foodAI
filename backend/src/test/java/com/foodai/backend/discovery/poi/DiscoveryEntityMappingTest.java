package com.foodai.backend.discovery.poi;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.util.*;
import java.util.regex.Pattern;
import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.MySQLDialect;
import org.hibernate.engine.jdbc.connections.spi.ConnectionProvider;
import org.hibernate.mapping.Column;
import org.hibernate.mapping.Table;
import org.hibernate.tool.schema.extract.spi.ColumnInformation;
import org.hibernate.tool.schema.internal.GroupedSchemaValidatorImpl;
import org.hibernate.tool.schema.internal.HibernateSchemaManagementTool;
import org.hibernate.tool.schema.spi.SchemaFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Real Hibernate MySQL mapping/type validator, using approved DDL instead of a live database. */
class DiscoveryEntityMappingTest {
    record DdlColumn(String name, String type, String args, boolean nullable) {
        String declaration() { return type + args; }
        int jdbcType() {
            return switch(type) {
                case "bigint" -> Types.BIGINT;
                case "int" -> Types.INTEGER;
                case "tinyint" -> Types.TINYINT;
                case "varchar" -> Types.VARCHAR;
                case "decimal" -> Types.DECIMAL;
                case "datetime" -> Types.TIMESTAMP;
                case "enum" -> Types.CHAR;
                case "json" -> Types.LONGVARCHAR;
                default -> throw new AssertionError("Unsupported DDL type: " + type);
            };
        }
    }

    static final class TypeValidator extends GroupedSchemaValidatorImpl {
        TypeValidator() { super(new HibernateSchemaManagementTool(), SchemaFilter.ALL); }
        void check(Table table, Column column, ColumnInformation information, Metadata metadata) {
            validateColumnType(table, column, information, metadata, metadata.getDatabase().getDialect());
        }
    }

    @Test
    void allDiscoveryColumnsMatchApprovedDdlWithoutDatabase__AC9() throws Exception {
        var ddl = readDdl();
        ConnectionProvider forbiddenConnections = mock(ConnectionProvider.class);
        when(forbiddenConnections.getConnection()).thenThrow(new AssertionError("Database access forbidden in mapping test"));
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .addService(ConnectionProvider.class, forbiddenConnections)
                .build();
        try {
            Metadata metadata = new MetadataSources(registry).addAnnotatedClass(OverturePoi.class)
                    .addAnnotatedClass(PoiAssessment.class).buildMetadata();
            TypeValidator validator = new TypeValidator();
            List<Executable> checks = new ArrayList<>();
            Set<String> mappedTables = new TreeSet<>();
            int columnsChecked = 0;
            for (Table table : metadata.collectTableMappings()) {
                mappedTables.add(table.getName());
                Map<String, DdlColumn> expected = ddl.get(table.getName());
                assertNotNull(expected, "Unexpected mapped table " + table.getName());
                Set<String> mappedNames = new TreeSet<>();
                for (Column column : table.getColumns()) {
                    columnsChecked++;
                    mappedNames.add(column.getName());
                    DdlColumn sql = expected.get(column.getName());
                    assertNotNull(sql, "Column missing from approved DDL: " + column.getName());
                    String resolved = column.getSqlType(metadata);
                    System.out.printf("MAPPING %s.%s: DDL=%s, Hibernate=%s, JDBC=%d, nullable=%s%n",
                            table.getName(), column.getName(), sql.declaration(), resolved,
                            column.getSqlTypeCode(metadata), column.isNullable());
                    String label = table.getName() + "." + column.getName();
                    checks.add(() -> assertEquals(sql.nullable(), column.isNullable(), label + " nullability"));
                    checks.add(() -> assertEquals(normalize(sql.declaration()), normalize(resolved), label + " type/size/precision/enum values"));
                    ColumnInformation information = mock(ColumnInformation.class);
                    when(information.getTypeCode()).thenReturn(sql.jdbcType());
                    when(information.getTypeName()).thenReturn(sql.type());
                    when(information.getNullable()).thenReturn(sql.nullable());
                    checks.add(() -> assertDoesNotThrow(() -> validator.check(table, column, information, metadata), label + " Hibernate schema type validation"));
                }
                checks.add(() -> assertEquals(expected.keySet(), mappedNames, table.getName() + " column set"));
                checks.add(() -> assertEquals(List.of("id"), table.getPrimaryKey().getColumns().stream().map(Column::getName).toList(), table.getName() + " PK"));
            }
            checks.add(() -> assertEquals(ddl.keySet(), mappedTables, "Exactly the two discovery tables"));
            System.out.printf("MAPPING TOTAL: %d tables, %d columns; no SessionFactory built and no schema action requested%n", mappedTables.size(), columnsChecked);
            assertAll("Full discovery entity vs approved DDL", checks);
            verify(forbiddenConnections, never()).getConnection();
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }

    @Test
    void reviewPriorityKeepsIntegerAndNullableSemantics__AC9() throws Exception {
        assertEquals(Integer.class, PoiAssessment.class.getDeclaredField("reviewPriority").getType());
        assertEquals(Integer.class, PoiAssessment.class.getMethod("getReviewPriority").getReturnType());
        PoiAssessment assessment = new PoiAssessment();
        assertNull(assessment.getReviewPriority());
        for (Integer value : Arrays.asList(1, 2, 3, 4, 5, null)) {
            assessment.setReviewPriority(value);
            assertEquals(value, assessment.getReviewPriority());
        }
    }

    @Test
    void identityAndRelationshipMappingsKeepDatabaseOwnership__AC9() throws Exception {
        for (Class<?> entity : List.of(OverturePoi.class, PoiAssessment.class)) {
            assertEquals(jakarta.persistence.GenerationType.IDENTITY,
                    entity.getDeclaredField("id").getAnnotation(jakarta.persistence.GeneratedValue.class).strategy());
        }
        var relation = PoiAssessment.class.getDeclaredField("poi");
        assertEquals(OverturePoi.class, relation.getType());
        assertEquals("poi_id", relation.getAnnotation(jakarta.persistence.JoinColumn.class).name());
        assertFalse(relation.getAnnotation(jakarta.persistence.JoinColumn.class).nullable());
        assertEquals(jakarta.persistence.FetchType.LAZY, relation.getAnnotation(jakarta.persistence.ManyToOne.class).fetch());
        assertEquals(0, relation.getAnnotation(jakarta.persistence.ManyToOne.class).cascade().length);
    }

    @Test
    @SuppressWarnings("unchecked")
    void tinyintJdbcBindingAndExtractionPreserveIntegerValues__AC9() throws Exception {
        ConnectionProvider forbiddenConnections = mock(ConnectionProvider.class);
        when(forbiddenConnections.getConnection()).thenThrow(new AssertionError("Database access forbidden"));
        var registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.dialect", MySQLDialect.class.getName())
                .applySetting("hibernate.boot.allow_jdbc_metadata_access", false)
                .addService(ConnectionProvider.class, forbiddenConnections).build();
        try {
            Metadata metadata = new MetadataSources(registry).addAnnotatedClass(OverturePoi.class)
                    .addAnnotatedClass(PoiAssessment.class).buildMetadata();
            var type = (org.hibernate.type.BasicType<Integer>) metadata.getEntityBinding(PoiAssessment.class.getName())
                    .getProperty("reviewPriority").getType();
            assertEquals(Integer.class, type.getJavaType());
            assertEquals(Types.TINYINT, type.getJdbcType().getJdbcTypeCode());
            var statement = mock(java.sql.PreparedStatement.class);
            var result = mock(java.sql.ResultSet.class);
            for (int value = 1; value <= 5; value++) {
                reset(statement, result);
                type.getJdbcValueBinder().bind(statement, value, 1, null);
                verify(statement).setByte(1, (byte) value);
                when(result.getByte(1)).thenReturn((byte) value);
                when(result.wasNull()).thenReturn(false);
                assertEquals(value, type.getJdbcValueExtractor().extract(result, 1, null));
            }
            reset(statement, result);
            type.getJdbcValueBinder().bind(statement, null, 1, null);
            verify(statement).setNull(1, Types.TINYINT);
            when(result.wasNull()).thenReturn(true);
            assertNull(type.getJdbcValueExtractor().extract(result, 1, null));
            verify(forbiddenConnections, never()).getConnection();
        } finally { StandardServiceRegistryBuilder.destroy(registry); }
    }

    static Map<String, Map<String, DdlColumn>> readDdl() throws Exception {
        String sql = Files.readString(Path.of(System.getProperty("basedir", "."))
                .resolve("../Database/migrations/drafts/20261203_discovery_poi_forward.sql"));
        var tablePattern = Pattern.compile("CREATE TABLE IF NOT EXISTS (\\w+)\\s*\\((.*?)\\)\\s*ENGINE", Pattern.DOTALL);
        var columnPattern = Pattern.compile("^([a-z_]+)\\s+(BIGINT|INT|TINYINT|VARCHAR|DECIMAL|DATETIME|JSON|ENUM)\\b(.*)$", Pattern.DOTALL);
        Map<String, Map<String, DdlColumn>> result = new TreeMap<>();
        var tables = tablePattern.matcher(sql);
        while (tables.find()) {
            Map<String, DdlColumn> columns = new TreeMap<>();
            for (String definition : definitions(tables.group(2))) {
                var c = columnPattern.matcher(definition.trim());
                if (!c.matches()) continue; // DDL-owned indexes/constraints are not extra mapped columns.
                String tail = c.group(3).trim();
                String args = tail.startsWith("(") ? tail.substring(0, tail.indexOf(')') + 1) : "";
                boolean nullable = !Pattern.compile("NOT\\s+NULL|PRIMARY\\s+KEY").matcher(tail).find();
                columns.put(c.group(1), new DdlColumn(c.group(1), c.group(2).toLowerCase(Locale.ROOT), args, nullable));
            }
            result.put(tables.group(1), columns);
        }
        assertEquals(Set.of("discovery_pois", "discovery_poi_assessments"), result.keySet());
        return result;
    }

    static List<String> definitions(String text) {
        List<String> result = new ArrayList<>(); int depth = 0; boolean quote = false; int start = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (quote && ch == '\\') { i++; continue; }
            if (ch == '\'') quote = !quote;
            if (!quote) {
                if (ch == '(') depth++; else if (ch == ')') depth--;
                else if (ch == ',' && depth == 0) { result.add(text.substring(start, i)); start = i + 1; }
            }
        }
        result.add(text.substring(start)); return result;
    }

    static String normalize(String type) {
        String normalized = type.toLowerCase(Locale.ROOT).replaceAll("\\s+", "").replace("integer", "int").replace("numeric", "decimal");
        if (normalized.startsWith("enum(")) {
            return "enum(" + String.join(",", new TreeSet<>(Arrays.asList(normalized.substring(5, normalized.length() - 1).split(",")))) + ")";
        }
        return normalized;
    }
}
